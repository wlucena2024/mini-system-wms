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
import mini.system.wms.api.dto.armazem.MeuAcessoRequest;
import mini.system.wms.api.dto.armazem.SituacaoUsuarioRequest;
import mini.system.wms.api.dto.armazem.UsuarioUnidadeResponse;
import mini.system.wms.service.ArmazemService;

@Path("/api/usuarios")
@Produces(MediaType.APPLICATION_JSON)
public class UsuariosDaUnidadeResource {
    private final ArmazemService service;

    public UsuariosDaUnidadeResource(ArmazemService service) {
        this.service = service;
    }

    @GET
    public List<UsuarioUnidadeResponse> listar() {
        return service.listarUsuarios(null);
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    public Response criar(@NotNull @Valid OperadorRequest request) {
        return Response.status(Response.Status.CREATED).entity(service.criarOperador(null, request))
                .header("Cache-Control", "no-store").build();
    }

    @PUT
    @Path("/meu-acesso")
    @Consumes(MediaType.APPLICATION_JSON)
    public ArmazemService.AtualizacaoMeuAcesso editarMeuAcesso(@NotNull @Valid MeuAcessoRequest request) {
        return service.editarMeuAcesso(request);
    }

    @PUT
    @Path("/{id}")
    @Consumes(MediaType.APPLICATION_JSON)
    public UsuarioUnidadeResponse editar(@PathParam("id") Long id, @NotNull @Valid OperadorRequest request) {
        return service.editarOperador(null, id, request);
    }

    @PUT
    @Path("/{id}/situacao")
    @Consumes(MediaType.APPLICATION_JSON)
    public UsuarioUnidadeResponse situacao(@PathParam("id") Long id, @NotNull @Valid SituacaoUsuarioRequest request) {
        return service.alterarSituacaoOperador(null, id, request.status(), request.motivo());
    }

    @POST
    @Path("/{id}/redefinir-senha")
    public Response redefinir(@PathParam("id") Long id) {
        return Response.ok(service.redefinirSenhaOperador(null, id)).header("Cache-Control", "no-store").build();
    }
}
