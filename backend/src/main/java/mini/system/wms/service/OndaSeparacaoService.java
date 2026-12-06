package mini.system.wms.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.TreeSet;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import mini.system.wms.api.dto.expedicao.ColetorSaidaResponse;
import mini.system.wms.entity.Pedido;
import mini.system.wms.entity.enums.EtapaSaida;
import mini.system.wms.exception.AcessoNegadoException;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.security.ArmazemAutenticado;

@ApplicationScoped
public class OndaSeparacaoService {
    public enum Criterio { ROTA, TRANSPORTADORA, HORARIO_CORTE }
    public record Cadastro(@NotNull Criterio criterio, @NotBlank @Size(max = 100) String referencia,
            @NotNull @Size(min = 2, max = 40) List<@NotNull @Positive Long> pedidos) {}
    public record Leitura(@Positive long pedidoId, @Positive long produtoId, @Positive Long enderecoId,
            @Positive Long saldoLoteId, @NotBlank @Pattern(regexp = "[0-9]{1,32}") String codigo,
            @Pattern(regexp = "C[0-9]{1,19}") String caixaCodigo) {}
    public record Resumo(long id, String criterio, String referencia, String situacao, int pedidos) {}
    public record Passo(long produtoId, String sku, String produto, Long enderecoId, String endereco,
            Long saldoLoteId, String lote, long restante, boolean bloqueado) {}
    public record Ordem(long id, String numero, String situacao, String motivo, List<Passo> passos, String caixaCodigo) {}
    public record Detalhe(Resumo onda, List<Ordem> pedidos) {}
    public record PedidoElegivel(long id, String numero, String cliente) {}

    private static final String ONDAS = """
            select o.id,o.criterio,o.referencia,
                case when o.cancelada_em is not null then 'CANCELADA' when o.encerrada_em is not null
                     then 'ENCERRADA' else 'ABERTA' end,
                (select count(*) from onda_separacao_pedido op where op.onda_id = o.id)
            from onda_separacao o
            """;

    private final EntityManager em;
    private final ArmazemAutenticado autenticado;
    private final ColetorSaidaService coletor;
    private final EstrategiaService estrategias;
    private final CheckoutService checkout;

    public OndaSeparacaoService(EntityManager em, ArmazemAutenticado autenticado, ColetorSaidaService coletor,
            EstrategiaService estrategias, CheckoutService checkout) {
        this.em = em;
        this.autenticado = autenticado;
        this.coletor = coletor;
        this.estrategias = estrategias;
        this.checkout = checkout;
    }

    public List<Resumo> listar(int pagina) {
        return em.unwrap(org.hibernate.Session.class).createNativeQuery(ONDAS + " order by (o.encerrada_em is not null or o.cancelada_em is not null),o.id desc",
                Object[].class).setFirstResult(pagina * 50).setMaxResults(50).getResultList().stream()
                .map(OndaSeparacaoService::resumo).toList();
    }

    public List<PedidoElegivel> elegiveis() {
        supervisor();
        exigirColetor();
        var ocupados = em.unwrap(org.hibernate.Session.class)
                .createNativeQuery("select pedido_id from onda_separacao_pedido where liberado_em is null", Long.class)
                .getResultList().stream().collect(Collectors.toSet());
        return coletor.listar(EtapaSaida.SEPARACAO).stream().filter(p -> !ocupados.contains(p.id()))
                .map(p -> new PedidoElegivel(p.id(), p.pedidoNumero(), p.cliente())).toList();
    }

    public Detalhe criar(Cadastro dados) {
        supervisor();
        exigirColetor();
        var ids = new TreeSet<>(dados.pedidos());
        if (ids.size() != dados.pedidos().size()) throw new BusinessException("Cada pedido pode aparecer uma vez na onda.");
        for (var id : ids) {
            if (em.find(Pedido.class, id, LockModeType.PESSIMISTIC_WRITE) == null) throw new EntityNotFoundException("Pedido não encontrado.");
        }
        var elegiveis = elegiveis().stream().map(PedidoElegivel::id).collect(Collectors.toSet());
        if (!elegiveis.containsAll(ids)) throw new ConflictException("Um pedido já pertence a outra onda ou saiu da separação.");
        long onda = id(em.createNativeQuery("""
                insert into onda_separacao (criterio,referencia,criada_por)
                values (:criterio,:referencia,:usuario) returning id
                """).setParameter("criterio", dados.criterio().name()).setParameter("referencia", dados.referencia().strip())
                .setParameter("usuario", autenticado.exigirUsuario().login).getSingleResult());
        for (var pedido : ids) {
            em.createNativeQuery("insert into onda_separacao_pedido (onda_id,pedido_id,caixa_codigo) values (:onda,:pedido,:caixa)")
                    .setParameter("onda", onda).setParameter("pedido", pedido).setParameter("caixa", "C" + pedido).executeUpdate();
        }
        return consultar(onda);
    }

    public Detalhe consultar(long onda) {
        var resumo = buscar(onda);
        var caixas = new java.util.HashMap<Long, String>();
        for (var row : em.unwrap(org.hibernate.Session.class).createNativeQuery(
                "select pedido_id,caixa_codigo from onda_separacao_pedido where onda_id = :onda", Object[].class)
                .setParameter("onda", onda).getResultList()) {
            caixas.put(id(row[0]), (String) row[1]);
        }
        return new Detalhe(resumo, pedidosDaOnda(onda).stream()
                .map(p -> ordem(p, "ABERTA".equals(resumo.situacao()), caixas.get(p.id))).toList());
    }

    public Ordem ler(long onda, Leitura leitura) {
        exigirColetor();
        bloquearAberta(onda);
        String caixa = exigirPedido(onda, leitura.pedidoId());
        if (caixa != null && !caixa.equals(leitura.caixaCodigo())) {
            throw new ConflictException("Leia a etiqueta da caixa vinculada a este pedido antes de registrar a retirada.");
        }
        var resposta = coletor.ler(EtapaSaida.SEPARACAO, leitura.pedidoId(), leitura.codigo(),
                autenticado.exigirUsuario().login, leitura.enderecoId(), leitura.saldoLoteId(), leitura.produtoId());
        return ordem(resposta, caixa);
    }

    public Ordem concluirPedido(long onda, long pedidoId) {
        exigirColetor();
        bloquearAberta(onda);
        String caixa = exigirPedido(onda, pedidoId);
        coletor.concluirSeparacao(pedidoId);
        return ordem(em.find(Pedido.class, pedidoId), false, caixa);
    }

    public Resumo encerrar(long onda, boolean cancelar) {
        supervisor();
        bloquearAberta(onda);
        if (!cancelar && pedidosDaOnda(onda).stream().map(p -> ordem(p, true, null))
                .anyMatch(p -> List.of("PENDENTE","PRONTO","DIVERGENCIA").contains(p.situacao()))) {
            throw new ConflictException("Ainda há pedidos aguardando separação ou decisão sobre divergência.");
        }
        String campo = cancelar ? "cancelada_em" : "encerrada_em";
        em.createNativeQuery("update onda_separacao set " + campo + " = localtimestamp where id = :id")
                .setParameter("id", onda).executeUpdate();
        em.createNativeQuery("update onda_separacao_pedido set liberado_em = localtimestamp where onda_id = :id")
                .setParameter("id", onda).executeUpdate();
        return buscar(onda);
    }

    private List<Pedido> pedidosDaOnda(long onda) {
        return em.unwrap(org.hibernate.Session.class).createNativeQuery("""
                select p.* from onda_separacao_pedido op join pedido p on p.id = op.pedido_id
                where op.onda_id = :onda order by p.id
                """, Pedido.class).setParameter("onda", onda).getResultList();
    }

    private String exigirPedido(long onda, long pedido) {
        var caixas = em.createNativeQuery("select caixa_codigo from onda_separacao_pedido where onda_id = :onda and pedido_id = :pedido")
                .setParameter("onda", onda).setParameter("pedido", pedido).getResultList();
        if (caixas.isEmpty()) {
            throw new EntityNotFoundException("Pedido não encontrado na onda.");
        }
        return (String) caixas.getFirst();
    }

    private void bloquearAberta(long id) {
        var linha = em.createNativeQuery("select id from onda_separacao where id = :id for update")
                .setParameter("id", id).getSingleResultOrNull();
        if (linha == null) throw new EntityNotFoundException("Onda não encontrada.");
        if (!"ABERTA".equals(buscar(id).situacao())) throw new ConflictException("A onda já foi encerrada.");
    }

    private Resumo buscar(long id) {
        var row = em.unwrap(org.hibernate.Session.class).createNativeQuery(ONDAS + " where o.id = :id", Object[].class)
                .setParameter("id", id).getSingleResultOrNull();
        if (row == null) throw new EntityNotFoundException("Onda não encontrada.");
        return resumo(row);
    }

    private Ordem ordem(Pedido pedido, boolean aberto, String caixa) {
        if (pedido.separadoEm != null) return new Ordem(pedido.id, pedido.numero, "SEPARADO", null, List.of(), caixa);
        if (!aberto) return new Ordem(pedido.id, pedido.numero, "LIBERADO", null, List.of(), caixa);
        if (!coletor.separacaoDisponivel(pedido)) {
            return new Ordem(pedido.id, pedido.numero, "INDISPONIVEL", "O pedido saiu da fila de separação.", List.of(), caixa);
        }
        return ordem(coletor.detalhes(EtapaSaida.SEPARACAO, pedido.id), caixa);
    }

    private Ordem ordem(ColetorSaidaResponse resposta, String caixa) {
        long id = resposta.documento().id();
        String numero = resposta.documento().pedidoNumero();
        if (resposta.divergenciaPendente() != null) {
            return new Ordem(id, numero, "DIVERGENCIA", resposta.divergenciaPendente(), List.of(), caixa);
        }
        var passos = new ArrayList<Passo>();
        for (var item : resposta.itens()) {
            long restante = item.quantidade() - item.quantidadeConferida();
            if (restante <= 0) continue;
            if (!item.lotes().isEmpty()) {
                for (var lote : item.lotes()) {
                    adicionar(passos, item, lote.enderecoId(), lote.endereco(), lote.saldoId(), lote.lote(),
                            lote.quantidade() - lote.separadas(), lote.bloqueado());
                }
                continue;
            }
            for (var endereco : item.enderecos()) {
                int naPosicao = endereco.quantidade() - endereco.separadas();
                adicionar(passos, item, endereco.enderecoId(), endereco.codigo(), null, null, naPosicao, false);
                restante -= naPosicao;
            }
            adicionar(passos, item, null, null, null, null, restante, false);
        }
        boolean completo = !resposta.itens().isEmpty() && resposta.itens().stream()
                .allMatch(item -> item.quantidadeConferida() == item.quantidade());
        return new Ordem(id, numero, completo ? "PRONTO" : "PENDENTE", null, passos, caixa);
    }

    private static void adicionar(List<Passo> passos, ColetorSaidaResponse.Item item, Long enderecoId, String endereco,
            Long saldoLote, String lote, long restante, boolean bloqueado) {
        if (restante > 0) passos.add(new Passo(item.produtoId(), item.produtoCodigo(), item.produtoNome(), enderecoId,
                endereco, saldoLote, lote, restante, bloqueado));
    }

    private void exigirColetor() {
        if (!estrategias.coletoresSaidaDisponiveis() && !checkout.disponivel()) {
            throw new AcessoNegadoException("Ative os coletores de saída da unidade.");
        }
    }

    private void supervisor() {
        if (!autenticado.ehSupervisor()) throw new AcessoNegadoException("A gestão da onda exige um supervisor.");
    }

    private static Resumo resumo(Object[] r) {
        return new Resumo(id(r[0]), (String) r[1], (String) r[2], (String) r[3], ((Number) r[4]).intValue());
    }
    private static long id(Object valor) { return ((Number) Objects.requireNonNull(valor)).longValue(); }
}
