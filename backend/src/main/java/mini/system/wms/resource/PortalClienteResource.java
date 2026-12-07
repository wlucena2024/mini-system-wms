package mini.system.wms.resource;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.hibernate.Session;
import mini.system.wms.entity.Pedido;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.service.ComprovanteEntregaService;
import mini.system.wms.service.OperacaoIdempotente;
import mini.system.wms.service.PortalClienteAcesso;
import mini.system.wms.service.PortalClienteAcesso.Acesso;
import mini.system.wms.service.SolicitacaoDevolucaoService;

@Transactional
@Path("/api/portal-cliente")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class PortalClienteResource {
    public record Resumo(long id, String numero, LocalDate data, String status, Long cargaId, String estadoTransporte,
            String rastreio, String transportadora, boolean comprovante, String recebidoPor, LocalDateTime recebidoEm) {}
    public record Painel(String cliente, List<Resumo> pedidos, boolean temMais) {}
    public record Evento(String evento, LocalDateTime em) {}
    public record Detalhe(Resumo pedido, List<Evento> eventos, List<SolicitacaoDevolucaoService.Opcao> itens,
            List<SolicitacaoDevolucaoService.Solicitacao> devolucoes) {}

    private static final String PEDIDOS = """
            select p.id, p.numero, p.data, p.status, c.id, c.estado, c.rastreio, c.transportadora,
                pr.pedido_id is not null, pr.recebido_por, pr.recebido_em
            from pedido p
            left join lateral (
                select c.id, c.estado, c.rastreio, c.transportadora from expedicao e
                join carga_expedicao x on x.armazem_id = e.armazem_id and x.expedicao_id = e.id
                join carga_transporte c on c.armazem_id = x.armazem_id and c.id = x.carga_id
                where e.armazem_id = p.armazem_id and e.pedido_id = p.id order by c.id desc limit 1
            ) c on true
            left join comprovante_entrega pr on pr.armazem_id = p.armazem_id and pr.pedido_id = p.id and pr.carga_id = c.id
            where p.armazem_id = :unidade and p.cliente_id = :cliente
            """;
    private final EntityManager em;
    private final PortalClienteAcesso acesso;
    private final ComprovanteEntregaService comprovantes;
    private final SolicitacaoDevolucaoService devolucoes;
    private final OperacaoIdempotente idempotencia;

    public PortalClienteResource(EntityManager em, PortalClienteAcesso acesso, ComprovanteEntregaService comprovantes,
            SolicitacaoDevolucaoService devolucoes, OperacaoIdempotente idempotencia) {
        this.em = em;
        this.acesso = acesso;
        this.comprovantes = comprovantes;
        this.devolucoes = devolucoes;
        this.idempotencia = idempotencia;
    }

    @GET
    public Response listar(@HeaderParam(HttpHeaders.AUTHORIZATION) String token, @QueryParam("pagina") @DefaultValue("0") int pagina,
            @QueryParam("busca") @DefaultValue("") @Size(max = 120) String busca) {
        var cliente = acesso.exigir(token);
        if (pagina < 0 || pagina > Integer.MAX_VALUE / 30) throw new BusinessException("Página inválida.");
        var registros = consulta(cliente, """
                and (position(lower(:busca) in lower(p.numero)) > 0 or position(lower(:busca) in lower(c.rastreio)) > 0)
                order by p.id desc
                """).setParameter("busca", busca.strip()).setFirstResult(pagina * 30).setMaxResults(31).getResultList();
        return json(new Painel(cliente.nome(), registros.stream().limit(30).map(PortalClienteResource::resumo).toList(), registros.size() > 30));
    }

    @GET @Path("/pedidos/{id}")
    public Response detalhe(@HeaderParam(HttpHeaders.AUTHORIZATION) String token, @PathParam("id") long id) {
        var cliente = acesso.exigir(token);
        Resumo resumo = pedido(cliente, id);
        List<Evento> eventos = resumo.cargaId() == null ? List.of() : em.unwrap(Session.class).createNativeQuery("""
                select evento, coalesce(ocorrido_em at time zone 'America/Sao_Paulo', registrado_em)
                from carga_evento where armazem_id = :unidade and carga_id = :carga and evento in ('COLETA','ENTREGA')
                order by id
                """, Object[].class).setParameter("unidade", cliente.unidade()).setParameter("carga", resumo.cargaId())
                .getResultList().stream().map(r -> new Evento((String) r[0], hora(r[1]))).toList();
        var pedido = em.find(Pedido.class, id);
        return json(new Detalhe(resumo, eventos, devolucoes.opcoes(pedido, cliente.unidade()), devolucoes.doPedido(cliente.unidade(), id)));
    }

    @GET @Path("/pedidos/{id}/comprovante") @Produces(MediaType.WILDCARD)
    public Response baixar(@HeaderParam(HttpHeaders.AUTHORIZATION) String token, @PathParam("id") long id) {
        var cliente = acesso.exigir(token);
        Resumo pedido = pedido(cliente, id);
        if (!pedido.comprovante()) throw new EntityNotFoundException("Comprovante não encontrado.");
        return comprovantes.baixar(cliente.unidade(), pedido.cargaId(), id);
    }

    @POST @Path("/pedidos/{id}/devolucoes")
    public Response solicitar(@HeaderParam(HttpHeaders.AUTHORIZATION) String token, @PathParam("id") long id,
            @HeaderParam("Idempotency-Key") UUID chave, @Valid @NotNull SolicitacaoDevolucaoService.PedidoDevolucao dados) {
        var cliente = acesso.exigir(token);
        pedido(cliente, id);
        return json(idempotencia.executar(chave, List.of("devolucao-portal", cliente.cliente(), id, dados),
                () -> devolucoes.solicitar(cliente.unidade(), cliente.cliente(), id, dados)));
    }

    private Resumo pedido(Acesso cliente, long id) {
        var registro = consulta(cliente, " and p.id = :id").setParameter("id", id).getSingleResultOrNull();
        if (registro == null) throw new EntityNotFoundException("Pedido não encontrado.");
        return resumo(registro);
    }

    private org.hibernate.query.NativeQuery<Object[]> consulta(Acesso cliente, String complemento) {
        return em.unwrap(Session.class).createNativeQuery(PEDIDOS + complemento, Object[].class)
                .setParameter("unidade", cliente.unidade()).setParameter("cliente", cliente.cliente());
    }

    private static Response json(Object dados) {
        return Response.ok(dados).header("Cache-Control", "private, no-store").build();
    }

    private static Resumo resumo(Object[] r) {
        return new Resumo(((Number) r[0]).longValue(), (String) r[1],
                r[2] instanceof java.sql.Date sql ? sql.toLocalDate() : (LocalDate) r[2], (String) r[3],
                r[4] == null ? null : ((Number) r[4]).longValue(), (String) r[5], (String) r[6], (String) r[7],
                (boolean) r[8], (String) r[9], hora(r[10]));
    }

    private static LocalDateTime hora(Object valor) {
        return valor instanceof java.sql.Timestamp ts ? ts.toLocalDateTime() : (LocalDateTime) valor;
    }
}
