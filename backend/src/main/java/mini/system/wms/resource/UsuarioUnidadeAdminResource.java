package mini.system.wms.resource;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import mini.system.wms.api.dto.armazem.OperadorRequest;
import mini.system.wms.api.dto.armazem.SituacaoUsuarioRequest;
import mini.system.wms.api.dto.armazem.UsuarioUnidadeResponse;
import mini.system.wms.service.ArmazemService;

@Path("/api/admin/armazens/{unidadeId}/usuarios")
@Produces(MediaType.APPLICATION_JSON)
public class UsuarioUnidadeAdminResource {
    public record AcessoRequest(@NotNull Boolean ativo) {}

    private final ArmazemService service;

    public UsuarioUnidadeAdminResource(ArmazemService service) {
        this.service = service;
    }

    @GET
    public List<UsuarioUnidadeResponse> listar(@PathParam("unidadeId") Long unidadeId) {
        return service.listarUsuarios(unidadeId);
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    public Response criar(@PathParam("unidadeId") Long unidadeId, @NotNull @Valid OperadorRequest request) {
        return Response.status(Response.Status.CREATED).entity(service.criarOperador(unidadeId, request))
                .header("Cache-Control", "no-store").build();
    }

    @PUT
    @Path("/{usuarioId}")
    @Consumes(MediaType.APPLICATION_JSON)
    public UsuarioUnidadeResponse editar(@PathParam("unidadeId") Long unidadeId,
            @PathParam("usuarioId") Long usuarioId, @NotNull @Valid OperadorRequest request) {
        return service.editarOperador(unidadeId, usuarioId, request);
    }

    @PUT
    @Path("/{usuarioId}/situacao")
    @Consumes(MediaType.APPLICATION_JSON)
    public UsuarioUnidadeResponse situacao(@PathParam("unidadeId") Long unidadeId,
            @PathParam("usuarioId") Long usuarioId, @NotNull @Valid SituacaoUsuarioRequest request) {
        return service.alterarSituacaoOperador(unidadeId, usuarioId, request.status(), request.motivo());
    }

    @PUT
    @Path("/{usuarioId}/acesso")
    @Consumes(MediaType.APPLICATION_JSON)
    public UsuarioUnidadeResponse alterarAcesso(@PathParam("unidadeId") Long unidadeId,
            @PathParam("usuarioId") Long usuarioId, @NotNull @Valid AcessoRequest request) {
        return service.alterarAcessoOperador(unidadeId, usuarioId, request.ativo());
    }

    @POST
    @Path("/{usuarioId}/redefinir-senha")
    public Response redefinirSenha(@PathParam("unidadeId") Long unidadeId, @PathParam("usuarioId") Long usuarioId) {
        return Response.ok(service.redefinirSenhaOperador(unidadeId, usuarioId))
                .header("Cache-Control", "no-store").build();
    }
}
