package mini.system.wms.resource;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;

import mini.system.wms.entity.Pedido;
import mini.system.wms.entity.enums.OrigemDocumento;
import mini.system.wms.entity.enums.PerfilUsuario;
import mini.system.wms.entity.enums.StatusPedido;
import mini.system.wms.exception.AcessoNegadoException;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.security.ArmazemAutenticado;
import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.service.MovimentacaoEstoqueService;
import mini.system.wms.service.LoteEstoqueService;
import mini.system.wms.service.OperacaoIdempotente;
import mini.system.wms.util.HorarioOperacional;

@OperacaoArmazem
@Transactional
@Path("/api/retornos")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class RetornoEstoqueResource {
    public record Entrada(Long pedidoId, @NotNull Long produtoId, @Positive int quantidade,
            @NotBlank @Size(max = 160) String motivo, Long saldoLoteId) {}
    public enum Destino { REINTEGRADA, BAIXADA }
    public record Decisao(@NotNull Destino destino, Long saldoLoteId) {}
    public record ItemPedido(Long produtoId, String codigo, String nome, int quantidade, boolean controlaLote,
            List<LoteEstoqueService.LoteExpedido> lotes) {}
    public record PedidoParaDevolucao(Long id, String numero, List<ItemPedido> itens) {}
    public record Registro(long id, String pedidoNumero, String produto, int quantidade, String estado, String motivo,
            LocalDateTime registradoEm, String registradoPor, LocalDateTime decididoEm, String decididoPor, String codigoLote,
            java.time.LocalDate validade, String endereco, boolean requerLote, Long solicitacaoId) {}

    private final EntityManager em;
    private final MovimentacaoEstoqueService estoque;
    private final ArmazemAutenticado autenticado;
    private final OperacaoIdempotente idempotencia;
    @jakarta.inject.Inject LoteEstoqueService lotes;

    public RetornoEstoqueResource(EntityManager em, MovimentacaoEstoqueService estoque,
            ArmazemAutenticado autenticado, OperacaoIdempotente idempotencia) {
        this.em = em;
        this.estoque = estoque;
        this.autenticado = autenticado;
        this.idempotencia = idempotencia;
    }

    @GET
    @SuppressWarnings("unchecked")
    public List<Registro> listar(@QueryParam("pagina") @DefaultValue("0") int pagina) {
        if (pagina < 0 || pagina > Integer.MAX_VALUE / 50) throw new BusinessException("Página inválida.");
        List<Object[]> rows = em.createNativeQuery("""
                select r.id, p.numero, pr.codigo || ' · ' || pr.nome, r.quantidade, r.estado, r.motivo, r.registrado_em,
                    r.registrado_por, r.decidido_em, r.decidido_por, l.codigo, l.validade, e.codigo,
                    r.pedido_id is not null and pr.controla_lote and r.saldo_lote_id is null, r.solicitacao_id
                from retorno_estoque r join produto pr on pr.id = r.produto_id
                left join pedido p on p.id = r.pedido_id
                left join saldo_lote s on s.id = r.saldo_lote_id
                left join lote_estoque l on l.id = s.lote_id
                left join endereco_estoque e on e.id = s.endereco_id order by r.id desc
                """).setFirstResult(pagina * 50).setMaxResults(50).getResultList();
        return rows.stream().map(r -> new Registro(numero(r[0]), (String) r[1], (String) r[2],
                (int) numero(r[3]), (String) r[4], (String) r[5], horario(r[6]), (String) r[7],
                horario(r[8]), (String) r[9], (String) r[10], LoteEstoqueService.data(r[11]), (String) r[12],
                (boolean) r[13], r[14] == null ? null : numero(r[14]))).toList();
    }

    @GET
    @Path("/pedidos")
    public PedidoParaDevolucao pedido(@QueryParam("numero") String numero) {
        if (numero == null || numero.isBlank()) throw new BusinessException("Informe o número do pedido.");
        var pedido = em.createQuery("""
                from Pedido p where p.numero = :numero and p.status = 'EXPEDIDO'
                """, Pedido.class).setParameter("numero", numero.strip()).getSingleResultOrNull();
        if (pedido == null) throw new EntityNotFoundException("Pedido expedido não encontrado.");
        var itens = pedido.itens.stream().filter(i -> i.quantidade > 0)
                .collect(java.util.stream.Collectors.groupingBy(i -> i.produto.id));
        return new PedidoParaDevolucao(pedido.id, pedido.numero, itens.values().stream()
                .map(linhas -> {
                    var produto = linhas.getFirst().produto;
                    int quantidade = linhas.stream().mapToInt(item -> item.quantidade).sum();
                    return new ItemPedido(produto.id, produto.codigo, produto.nome, quantidade, produto.controlaLote,
                            produto.controlaLote ? lotes.devolviveis(pedido.id, produto.id) : List.of());
                })
                .sorted(java.util.Comparator.comparing(ItemPedido::codigo)).toList());
    }

    @POST
    public Object registrar(@NotNull @Valid Entrada entrada, @HeaderParam("Idempotency-Key") UUID chave) {
        return idempotencia.executar(chave, List.of("retornos", entrada), () -> criar(entrada));
    }

    private long criar(Entrada entrada) {
        if (entrada.pedidoId() != null) {
            var pedido = em.find(Pedido.class, entrada.pedidoId(), LockModeType.PESSIMISTIC_WRITE);
            if (pedido == null) throw new EntityNotFoundException("Pedido não encontrado.");
            if (pedido.status != StatusPedido.EXPEDIDO) throw new ConflictException("A devolução exige um pedido expedido.");
            long expedidas = pedido.itens.stream().filter(item -> item.produto.id.equals(entrada.produtoId()))
                    .mapToLong(item -> item.quantidade).sum();
            long devolvidas = numero(em.createNativeQuery("""
                    select coalesce(sum(quantidade), 0) from retorno_estoque where pedido_id = :pedido and produto_id = :produto
                    """).setParameter("pedido", pedido.id).setParameter("produto", entrada.produtoId()).getSingleResult());
            if (entrada.quantidade() > expedidas - devolvidas) {
                throw new ConflictException("A quantidade supera o saldo ainda devolvível deste produto no pedido.");
            }
        }
        var produto = estoque.lockProdutos(List.of(entrada.produtoId())).getFirst();
        var lote = lotes.exigirSaldo(produto.id, entrada.saldoLoteId(), produto.controlaLote);
        if (lote != null && entrada.pedidoId() != null) {
            lotes.exigirDevolvivel(entrada.pedidoId(), produto.id, lote.saldoId(), entrada.quantidade());
        }
        var usuario = autenticado.exigirUsuario();
        long id = numero(em.createNativeQuery("""
                insert into retorno_estoque (pedido_id, produto_id, quantidade, motivo, registrado_em, registrado_por, saldo_lote_id)
                values (cast(:pedido as bigint), :produto, :quantidade, :motivo, :agora, :usuario, cast(:saldo as bigint)) returning id
                """).setParameter("pedido", entrada.pedidoId()).setParameter("produto", produto.id)
                .setParameter("saldo", entrada.saldoLoteId())
                .setParameter("quantidade", entrada.quantidade()).setParameter("motivo", entrada.motivo().strip())
                .setParameter("agora", HorarioOperacional.agora()).setParameter("usuario", usuario.login).getSingleResult());
        if (entrada.pedidoId() == null) {
            String observacao = "Transferência para quarentena · " + entrada.motivo().strip();
            if (lote == null) {
                estoque.registrarSaida(produto.id, entrada.quantidade(), OrigemDocumento.AVARIA, id, Long.toString(id), observacao);
            } else {
                estoque.retirarLote(produto.id, lote.saldoId(), entrada.quantidade(), OrigemDocumento.AVARIA, id, observacao);
            }
        }
        return id;
    }

    @GET
    @Path("/{id}/lotes")
    public List<LoteEstoqueService.LoteExpedido> lotesParaReintegrar(@PathParam("id") long id) {
        var row = (Object[]) em.createNativeQuery("""
                select r.pedido_id, r.produto_id, r.quantidade from retorno_estoque r
                join produto p on p.id = r.produto_id
                where r.id = :id and r.estado = 'QUARENTENA' and r.saldo_lote_id is null
                    and r.pedido_id is not null and p.controla_lote
                """).setParameter("id", id).getSingleResultOrNull();
        if (row == null) throw new EntityNotFoundException("Devolução pendente de identificação de lote não encontrada.");
        return lotes.devolviveis(numero(row[0]), numero(row[1])).stream()
                .filter(lote -> lote.devolvivel() >= numero(row[2])).toList();
    }

    @POST
    @Path("/{id}/decidir")
    public void decidir(@PathParam("id") long id, @NotNull @Valid Decisao decisao) {
        var usuario = autenticado.exigirUsuario();
        if (usuario.perfil != PerfilUsuario.SUPERVISOR) throw new AcessoNegadoException("Decisão exclusiva do supervisor.");
        var row = (Object[]) em.createNativeQuery("""
                select produto_id, quantidade, estado, pedido_id, saldo_lote_id from retorno_estoque where id = :id for update
                """).setParameter("id", id).getSingleResultOrNull();
        if (row == null) throw new EntityNotFoundException("Retorno não encontrado.");
        if (decisao.destino().name().equals(row[2])) return;
        if (!"QUARENTENA".equals(row[2])) throw new ConflictException("Este retorno já tem uma decisão.");
        if (decisao.destino() == Destino.REINTEGRADA) {
            var produto = estoque.lockProdutos(List.of(numero(row[0]))).getFirst();
            Long saldoLote = row[4] == null ? null : numero(row[4]);
            if (decisao.saldoLoteId() != null) {
                if (saldoLote != null || row[3] == null || !produto.controlaLote) {
                    throw new ConflictException("Este retorno não permite trocar o lote.");
                }
                saldoLote = decisao.saldoLoteId();
                lotes.exigirDevolvivel(numero(row[3]), produto.id, saldoLote, (int) numero(row[1]));
                em.createNativeQuery("update retorno_estoque set saldo_lote_id = :saldo where id = :id")
                        .setParameter("saldo", saldoLote).setParameter("id", id).executeUpdate();
            }
            lotes.exigirSaldo(produto.id, saldoLote, produto.controlaLote);
            if (saldoLote == null) {
                estoque.registrarEntrada(numero(row[0]), (int) numero(row[1]),
                        row[3] == null ? OrigemDocumento.AVARIA : OrigemDocumento.DEVOLUCAO, id, Long.toString(id),
                        "Reintegração após conferência da quarentena");
            } else {
                estoque.reintegrarLote(produto.id, saldoLote, (int) numero(row[1]), id, row[3] == null);
            }
        }
        em.createNativeQuery("""
                update retorno_estoque set estado = :estado, decidido_em = :agora, decidido_por = :usuario where id = :id
                """).setParameter("estado", decisao.destino().name()).setParameter("agora", HorarioOperacional.agora())
                .setParameter("usuario", usuario.login).setParameter("id", id).executeUpdate();
    }

    private static long numero(Object valor) { return ((Number) valor).longValue(); }

    private static LocalDateTime horario(Object valor) {
        return valor instanceof java.sql.Timestamp ts ? ts.toLocalDateTime() : (LocalDateTime) valor;
    }
}
