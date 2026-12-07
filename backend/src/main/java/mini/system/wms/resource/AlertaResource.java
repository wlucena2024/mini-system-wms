package mini.system.wms.resource;

import java.util.List;

import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.api.dto.alerta.AlertaResponse;
import mini.system.wms.api.dto.alerta.ProdutoBaixoEstoqueResponse;
import mini.system.wms.service.AlertaEstoqueService;
import mini.system.wms.service.CentralAlertasService;

/**
 * Endpoints de alertas de estoque baixo e consulta de produtos em estoque baixo.
 */
@Transactional
@OperacaoArmazem
@Path("/api/alertas")
@Produces(MediaType.APPLICATION_JSON)
@Tag(name = "Alertas")
public class AlertaResource {

    private final AlertaEstoqueService service;

    private final CentralAlertasService central;

    public AlertaResource(AlertaEstoqueService service, CentralAlertasService central) {
        this.service = service;
        this.central = central;
    }

    @GET
    @Path("/central/resumo")
    public CentralAlertasService.Resumo resumo() {
        return central.resumo();
    }

    @GET
    @Path("/central")
    public CentralAlertasService.Pagina central(
            @QueryParam("estado") @DefaultValue("ABERTOS") CentralAlertasService.Estado estado,
            @QueryParam("tipo") CentralAlertasService.Tipo tipo,
            @QueryParam("pagina") @DefaultValue("0") int pagina) {
        return central.listar(estado, tipo, pagina);
    }

    @POST
    @Path("/central/{id}/marcar-lido")
    public void marcarLidoCentral(@PathParam("id") long id) {
        central.marcarLido(id);
    }

    @GET @Path("/central/{id}/tratativa")
    public CentralAlertasService.Tratativa tratativa(@PathParam("id") long id) {
        return central.tratativa(id);
    }

    @PUT @Path("/central/{id}/tratativa") @Consumes(MediaType.APPLICATION_JSON)
    public CentralAlertasService.Tratativa registrarTratativa(@PathParam("id") long id,
            @NotNull @Valid CentralAlertasService.Edicao dados) {
        return central.registrarTratativa(id, dados);
    }

    @GET
    @Operation(summary = "Lista os alertas de estoque não lidos")
    public List<AlertaResponse> listar() {
        return service.listarNaoLidos().stream().map(AlertaResponse::from).toList();
    }

    @POST
    @Path("/{id}/marcar-lido")
    @Operation(summary = "Marca um alerta como lido")
    public AlertaResponse marcarLido(@PathParam("id") Long id) {
        return AlertaResponse.from(service.marcarLido(id));
    }

    @GET
    @Path("/produtos-baixo-estoque")
    @Operation(summary = "Lista produtos atualmente em estoque baixo")
    public List<ProdutoBaixoEstoqueResponse> produtosBaixoEstoque() {
        return service.listarProdutosBaixoEstoque().stream().map(ProdutoBaixoEstoqueResponse::from).toList();
    }
}
