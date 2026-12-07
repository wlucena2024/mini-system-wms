package mini.system.wms.service;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.hibernate.Session;
import mini.system.wms.entity.Pedido;
import mini.system.wms.entity.enums.StatusPedido;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.util.HorarioOperacional;

@ApplicationScoped
public class SolicitacaoDevolucaoService {
    public enum Estado { SOLICITADA, APROVADA, RECUSADA, RECEBIDA }
    public record Quantidade(@NotNull @Positive Long produtoId, @Positive int quantidade) {}
    public record PedidoDevolucao(@NotBlank @Size(max = 160) String motivo,
            @NotEmpty @Size(max = 100) List<@NotNull @Valid Quantidade> itens) {}
    public record Solicitacao(long id, long pedidoId, String pedido, String motivo, Estado estado, LocalDateTime solicitadaEm) {}
    public record Opcao(long produtoId, String descricao, long quantidade, long disponivel) {}
    public record ItemRecebido(@NotNull @Positive Long produtoId, @Positive int quantidade, @Positive Long saldoLoteId) {}
    public record Recebimento(@NotEmpty @Size(max = 250) List<@NotNull @Valid ItemRecebido> itens) {}
    public record Item(long produtoId, String descricao, int quantidade, boolean controlaLote, List<LoteEstoqueService.LoteExpedido> lotes) {}
    public record Detalhe(Solicitacao solicitacao, List<Item> itens) {}

    private static final String CONSULTA = """
            select s.id, s.pedido_id, p.numero, s.motivo, s.estado, s.solicitada_em
            from solicitacao_devolucao s join pedido p on p.id = s.pedido_id and p.armazem_id = s.armazem_id
            where s.armazem_id = :unidade
            """;
    private final EntityManager em;
    private final LoteEstoqueService lotes;

    public SolicitacaoDevolucaoService(EntityManager em, LoteEstoqueService lotes) {
        this.em = em;
        this.lotes = lotes;
    }

    public List<Opcao> opcoes(Pedido pedido, long unidade) {
        if (pedido.status != StatusPedido.EXPEDIDO) {
            return pedido.itens.stream().collect(java.util.stream.Collectors.groupingBy(item -> item.produto.id))
                    .values().stream().map(itens -> {
                        var p = itens.getFirst().produto;
                        return new Opcao(p.id, p.codigo + " · " + p.nome, itens.stream().mapToLong(i -> i.quantidade).sum(), 0);
                    }).sorted(Comparator.comparing(Opcao::descricao)).toList();
        }
        return em.unwrap(Session.class).createNativeQuery("""
                select i.produto_id, pr.codigo || ' · ' || pr.nome, sum(i.quantidade),
                    greatest(0, sum(i.quantidade) - coalesce((select sum(r.quantidade) from retorno_estoque r
                        where r.armazem_id = :unidade and r.pedido_id = :pedido and r.produto_id = i.produto_id), 0)
                    - coalesce((select sum(it.quantidade) from solicitacao_devolucao s
                        join solicitacao_devolucao_item it on it.armazem_id = s.armazem_id and it.solicitacao_id = s.id
                        where s.armazem_id = :unidade and s.pedido_id = :pedido and it.produto_id = i.produto_id
                            and s.estado in ('SOLICITADA','APROVADA')), 0))
                from pedido_item i join produto pr on pr.armazem_id = i.armazem_id and pr.id = i.produto_id
                where i.armazem_id = :unidade and i.pedido_id = :pedido
                group by i.produto_id, pr.codigo, pr.nome order by pr.codigo
                """, Object[].class).setParameter("unidade", unidade).setParameter("pedido", pedido.id)
                .getResultList().stream().map(r -> new Opcao(numero(r[0]), (String) r[1], numero(r[2]), numero(r[3]))).toList();
    }

    public Solicitacao solicitar(long unidade, long cliente, long pedidoId, PedidoDevolucao dados) {
        var pedido = em.find(Pedido.class, pedidoId, LockModeType.PESSIMISTIC_WRITE);
        if (pedido == null || pedido.clienteId == null || pedido.clienteId != cliente) throw pedidoNaoEncontrado();
        if (pedido.status != StatusPedido.EXPEDIDO) throw new ConflictException("A solicitação exige um pedido expedido.");
        Map<Long, Long> disponivel = new HashMap<>();
        for (Opcao item : opcoes(pedido, unidade)) disponivel.put(item.produtoId(), item.disponivel());
        Map<Long, Integer> itens = new TreeMap<>();
        for (Quantidade item : dados.itens()) {
            if (itens.putIfAbsent(item.produtoId(), item.quantidade()) != null) {
                throw new BusinessException("Envie apenas uma quantidade para cada produto.");
            }
            if (item.quantidade() > disponivel.getOrDefault(item.produtoId(), 0L)) {
                throw new ConflictException("A quantidade solicitada supera o saldo devolvível do pedido.");
            }
        }
        long id = numero(em.createNativeQuery("""
                insert into solicitacao_devolucao (armazem_id, pedido_id, motivo, solicitada_em)
                values (:unidade, :pedido, :motivo, :agora) returning id
                """).setParameter("unidade", unidade).setParameter("pedido", pedidoId)
                .setParameter("motivo", dados.motivo().strip()).setParameter("agora", HorarioOperacional.agora()).getSingleResult());
        itens.forEach((produto, quantidade) -> em.createNativeQuery("""
                insert into solicitacao_devolucao_item (armazem_id, solicitacao_id, produto_id, quantidade)
                values (:unidade, :id, :produto, :quantidade)
                """).setParameter("unidade", unidade).setParameter("id", id)
                .setParameter("produto", produto).setParameter("quantidade", quantidade).executeUpdate());
        return consultar(unidade, id, false);
    }

    public List<Solicitacao> listar(long unidade, Estado estado, int pagina) {
        if (pagina < 0 || pagina > Integer.MAX_VALUE / 50) throw new BusinessException("Página inválida.");
        return em.unwrap(Session.class).createNativeQuery(CONSULTA + """
                and (:estado = '' or s.estado = :estado) order by s.id desc
                """, Object[].class).setParameter("unidade", unidade).setParameter("estado", estado == null ? "" : estado.name())
                .setFirstResult(pagina * 50).setMaxResults(50).getResultList().stream().map(SolicitacaoDevolucaoService::mapear).toList();
    }

    public List<Solicitacao> doPedido(long unidade, long pedido) {
        return em.unwrap(Session.class).createNativeQuery(CONSULTA + " and s.pedido_id = :pedido order by s.id desc", Object[].class)
                .setParameter("unidade", unidade).setParameter("pedido", pedido).setMaxResults(50).getResultList().stream()
                .map(SolicitacaoDevolucaoService::mapear).toList();
    }

    public Detalhe detalhe(long unidade, long id, boolean bloquear) {
        var solicitacao = consultar(unidade, id, bloquear);
        var itens = em.unwrap(Session.class).createNativeQuery("""
                select i.produto_id, p.codigo || ' · ' || p.nome, i.quantidade, p.controla_lote
                from solicitacao_devolucao_item i join produto p on p.armazem_id = i.armazem_id and p.id = i.produto_id
                where i.armazem_id = :unidade and i.solicitacao_id = :id order by i.produto_id
                """, Object[].class).setParameter("unidade", unidade).setParameter("id", id).getResultList().stream().map(r -> {
                    long produto = numero(r[0]);
                    boolean controla = (boolean) r[3];
                    return new Item(produto, (String) r[1], ((Number) r[2]).intValue(), controla,
                            controla && solicitacao.estado() == Estado.APROVADA ? lotes.devolviveis(solicitacao.pedidoId(), produto) : List.of());
                }).toList();
        return new Detalhe(solicitacao, itens);
    }

    public void decidir(long unidade, long id, String ator, boolean aprovada) {
        var solicitacao = consultar(unidade, id, true);
        var estado = aprovada ? Estado.APROVADA : Estado.RECUSADA;
        if (solicitacao.estado() == estado) return;
        if (solicitacao.estado() != Estado.SOLICITADA) throw new ConflictException("A solicitação já foi analisada.");
        em.createNativeQuery("""
                update solicitacao_devolucao set estado = :estado, decidida_em = :agora, decidida_por = :ator
                where armazem_id = :unidade and id = :id
                """).setParameter("unidade", unidade).setParameter("id", id).setParameter("estado", estado.name())
                .setParameter("agora", HorarioOperacional.agora()).setParameter("ator", ator).executeUpdate();
    }

    public void concluirRecebimento(long unidade, long id, String ator) {
        em.createNativeQuery("""
                update solicitacao_devolucao set estado = 'RECEBIDA', recebida_em = :agora, recebida_por = :ator
                where armazem_id = :unidade and id = :id
                """).setParameter("unidade", unidade).setParameter("id", id)
                .setParameter("agora", HorarioOperacional.agora()).setParameter("ator", ator).executeUpdate();
    }

    private Solicitacao consultar(long unidade, long id, boolean bloquear) {
        var r = (Object[]) em.createNativeQuery(CONSULTA + " and s.id = :id" + (bloquear ? " for update of s" : ""))
                .setParameter("unidade", unidade).setParameter("id", id).getSingleResultOrNull();
        if (r == null) throw new EntityNotFoundException("Solicitação não encontrada.");
        return mapear(r);
    }

    private static Solicitacao mapear(Object[] r) {
        return new Solicitacao(numero(r[0]), numero(r[1]), (String) r[2], (String) r[3], Estado.valueOf((String) r[4]),
                r[5] instanceof java.sql.Timestamp ts ? ts.toLocalDateTime() : (LocalDateTime) r[5]);
    }

    private static long numero(Object valor) { return ((Number) valor).longValue(); }
    private static EntityNotFoundException pedidoNaoEncontrado() { return new EntityNotFoundException("Pedido não encontrado."); }
}
