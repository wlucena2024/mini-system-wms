package mini.system.wms.resource;

import java.util.List;

import jakarta.transaction.Transactional;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.api.dto.alerta.AlertaResponse;
import mini.system.wms.api.dto.alerta.ProdutoBaixoEstoqueResponse;
import mini.system.wms.service.AlertaEstoqueService;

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

    public AlertaResource(AlertaEstoqueService service) {
        this.service = service;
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
