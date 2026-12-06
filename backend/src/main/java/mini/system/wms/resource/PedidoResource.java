package mini.system.wms.resource;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.POST;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import mini.system.wms.api.dto.pedido.CadastroPedidoRequest;
import mini.system.wms.api.dto.pedido.ImportarCsvResult;
import mini.system.wms.api.dto.pedido.PedidoResponse;
import mini.system.wms.api.dto.pedido.RelatorioPedidoResponse;
import mini.system.wms.entity.enums.TipoPedido;
import mini.system.wms.entity.enums.StatusPedido;
import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.security.RotaUnidade;
import mini.system.wms.api.dto.PaginaConsulta;
import mini.system.wms.service.PedidoService;

/**
 * Endpoints de pedido: criação (respeitando a estratégia), listagem com filtro,
 * cancelamento, import via CSV ({@code text/csv}) e relatório físico-vs-virtual.
 */
@Transactional
@OperacaoArmazem
@Path("/api/pedidos")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Tag(name = "Pedidos")
public class PedidoResource {
    @jakarta.inject.Inject
    mini.system.wms.service.OperacaoIdempotente idempotencia;
    @jakarta.inject.Inject RotaUnidade rotaUnidade;
    @jakarta.inject.Inject mini.system.wms.service.CargaOperacaoService transporte;


    private final PedidoService service;

    public PedidoResource(PedidoService service) {
        this.service = service;
    }

    @GET @Path("/{id}/rastreio")
    public mini.system.wms.service.CargaOperacaoService.RastreioPedido rastreio(@PathParam("id") long id) {
        return transporte.rastreioDoPedido(id);
    }

    @POST
    @Operation(summary = "Cria um pedido (numeração e modo de baixa vêm da estratégia)")
    public Response criar(@NotNull @Valid CadastroPedidoRequest request, @HeaderParam("Idempotency-Key") UUID chave) {
        var resposta = idempotencia.executarComResposta(chave, List.of("criar-pedido", request),
                () -> PedidoResponse.from(service.criar(request)));
        return Response.created(URI.create(rotaUnidade.caminho("/api/pedidos") + "/" + resposta.get("id").asLong()))
                .entity(resposta).build();
    }

    @GET
    @Operation(summary = "Lista pedidos, filtrando por tipo e/ou período")
    public List<PedidoResponse> listar(
            @QueryParam("tipo") TipoPedido tipo,
            @QueryParam("status") StatusPedido status,
            @QueryParam("inicio") LocalDate inicio,
            @QueryParam("fim") LocalDate fim) {
        return service.listar(tipo, inicio, fim, status).stream().map(PedidoResponse::from).toList();
    }

    @GET
    @Path("/reservas")
    public List<PedidoResponse> reservas(@QueryParam("tipo") TipoPedido tipo,
            @QueryParam("inicio") LocalDate inicio, @QueryParam("fim") LocalDate fim) {
        return service.listar(tipo, inicio, fim, StatusPedido.RESERVADO).stream().map(PedidoResponse::from).toList();
    }

    @GET
    @Path("/paginados")
    public PaginaConsulta<PedidoResponse> listarPaginados(@QueryParam("tipo") TipoPedido tipo,
            @QueryParam("status") StatusPedido status, @QueryParam("inicio") LocalDate inicio,
            @QueryParam("fim") LocalDate fim, @QueryParam("busca") String busca,
            @QueryParam("pagina") @DefaultValue("0") int pagina, @QueryParam("limite") @DefaultValue("50") int limite) {
        return service.listarPagina(tipo, inicio, fim, status, busca, pagina, limite).mapear(PedidoResponse::from);
    }

    @GET
    @Path("/reservas/paginadas")
    public PaginaConsulta<PedidoResponse> listarReservasPaginadas(@QueryParam("tipo") TipoPedido tipo,
            @QueryParam("inicio") LocalDate inicio, @QueryParam("fim") LocalDate fim,
            @QueryParam("busca") String busca, @QueryParam("pagina") @DefaultValue("0") int pagina,
            @QueryParam("limite") @DefaultValue("50") int limite) {
        return listarPaginados(tipo, StatusPedido.RESERVADO, inicio, fim, busca, pagina, limite);
    }

    @POST
    @Path("/reservas/{id}/cancelar")
    @Consumes(MediaType.WILDCARD)
    public PedidoResponse cancelarReserva(@PathParam("id") Long id) {
        return PedidoResponse.from(service.cancelarReserva(id));
    }

    @GET
    @Path("/{id}")
    public PedidoResponse get(@PathParam("id") Long id) {
        return PedidoResponse.from(service.get(id));
    }

    @POST
    @Path("/{id}/cancelar")
    @Operation(summary = "Cancela um pedido (compensação de estoque conforme o modo)")
    public PedidoResponse cancelar(@PathParam("id") Long id) {
        return PedidoResponse.from(service.cancelar(id));
    }

    /**
     * Importa um pedido a partir de um corpo CSV cru ({@code text/csv}). O
     * {@code tipo} é validado no serviço (NIT-1). Em falha, o import é atômico e
     * retorna 422 com todas as linhas problemáticas no {@code ImportarCsvResult}.
     */
    @POST
    @Path("/importar-csv")
    @Consumes("text/csv")
    @Produces(MediaType.APPLICATION_JSON)
    @Operation(summary = "Importa um pedido a partir de um CSV (codigoProduto,quantidade)")
    public Response importarCsv(
            @QueryParam("tipo") TipoPedido tipo,
            @QueryParam("cliente") String cliente,
            @QueryParam("plataforma") String plataforma,
            @QueryParam("canalOperacional") mini.system.wms.entity.enums.CanalPedido canal,
            @jakarta.ws.rs.HeaderParam("Idempotency-Key") java.util.UUID chave,
            String csvBody) {
        var operacao = canal == null ? java.util.Arrays.asList("pedido-csv", tipo, cliente, plataforma, csvBody)
                : java.util.Arrays.asList("pedido-csv", tipo, cliente, plataforma, csvBody, canal);
        Object result = idempotencia.executar(chave, operacao,
                () -> service.importarCsv(csvBody, tipo, cliente, plataforma, canal));
        return Response.status(Response.Status.CREATED).entity(result).build();
    }

    @GET
    @Path("/relatorio")
    @Operation(summary = "Relatório de balanço físico vs. virtual no período (exclui CANCELADO)")
    public RelatorioPedidoResponse relatorio(
            @QueryParam("inicio") LocalDate inicio,
            @QueryParam("fim") LocalDate fim) {
        return service.relatorio(inicio, fim);
    }
}
