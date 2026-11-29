package mini.system.wms.resource;

import java.net.URI;
import java.util.List;

import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.api.dto.cadastroUnidade.CadastroUnidadeRequest;
import mini.system.wms.api.dto.cadastroUnidade.UnidadeResponse;
import mini.system.wms.service.UnidadeMedidaService;

/**
 * Endpoints de unidade de medida. Exclusão é lógica.
 */
@Transactional
@OperacaoArmazem
@Path("/api/unidades")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Tag(name = "Unidades de Medida")
public class UnidadeMedidaResource {

    private final UnidadeMedidaService service;

    public UnidadeMedidaResource(UnidadeMedidaService service) {
        this.service = service;
    }

    @GET
    public List<UnidadeResponse> listar() {
        return service.listar().stream().map(UnidadeResponse::from).toList();
    }

    @GET
    @Path("/{id}")
    public UnidadeResponse get(@PathParam("id") Long id) {
        return UnidadeResponse.from(service.get(id));
    }

    @POST
    public Response criar(@Valid CadastroUnidadeRequest request) {
        UnidadeResponse response = UnidadeResponse.from(service.criar(request));
        return Response.created(URI.create("/api/unidades/" + response.id())).entity(response).build();
    }

    @PUT
    @Path("/{id}")
    public UnidadeResponse atualizar(@PathParam("id") Long id, @Valid CadastroUnidadeRequest request) {
        return UnidadeResponse.from(service.atualizar(id, request));
    }

    @DELETE
    @Path("/{id}")
    @Operation(summary = "Exclusão lógica da unidade de medida (ativo = false)")
    public Response deletar(@PathParam("id") Long id) {
        service.deletar(id);
        return Response.noContent().build();
    }
}
