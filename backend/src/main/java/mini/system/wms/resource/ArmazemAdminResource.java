package mini.system.wms.resource;

import java.net.URI;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import mini.system.wms.api.dto.armazem.ArmazemRequest;
import mini.system.wms.api.dto.armazem.ArmazemResponse;
import mini.system.wms.api.dto.armazem.MotivoRequest;
import mini.system.wms.entity.enums.StatusArmazem;
import mini.system.wms.service.ArmazemService;

/** Painel do administrador geral: gestão de armazéns/lojas (acesso só MASTER, via filtro). */
@Path("/api/admin/armazens")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Tag(name = "Administração")
public class ArmazemAdminResource {

    private final ArmazemService service;

    public ArmazemAdminResource(ArmazemService service) {
        this.service = service;
    }

    @GET
    @Operation(summary = "Lista armazéns/lojas (filtro opcional por status)")
    public List<ArmazemResponse> listar(@QueryParam("status") StatusArmazem status) {
        return service.listar(status);
    }

    @GET
    @Path("/{id}")
    public ArmazemResponse buscar(@PathParam("id") Long id) {
        return service.buscar(id);
    }

    @POST
    @Operation(summary = "Cadastra armazém/loja e o seu usuário supervisor")
    public Response criar(@Valid ArmazemRequest request) {
        ArmazemResponse criado = service.criar(request);
        return Response.created(URI.create("/api/admin/armazens/" + criado.id())).entity(criado).build();
    }

    @PUT
    @Path("/{id}")
    @Operation(summary = "Edita os dados do armazém/loja")
    public ArmazemResponse atualizar(@PathParam("id") Long id, @Valid ArmazemRequest request) {
        return service.atualizar(id, request);
    }

    @POST
    @Path("/{id}/suspender")
    @Operation(summary = "Suspende o acesso (ex.: falta de pagamento da licença)")
    public ArmazemResponse suspender(@PathParam("id") Long id, @Valid MotivoRequest request) {
        return service.suspender(id, request != null ? request.motivo() : null);
    }

    @POST
    @Path("/{id}/inativar")
    @Operation(summary = "Inativa o armazém/loja")
    public ArmazemResponse inativar(@PathParam("id") Long id, @Valid MotivoRequest request) {
        return service.inativar(id, request != null ? request.motivo() : null);
    }

    @POST
    @Path("/{id}/reativar")
    @Operation(summary = "Reativa um armazém suspenso ou inativo")
    public ArmazemResponse reativar(@PathParam("id") Long id) {
        return service.reativar(id);
    }

    @POST
    @Path("/{id}/redefinir-senha")
    @Consumes(MediaType.WILDCARD)
    @Operation(summary = "Gera uma senha temporária para o supervisor da unidade")
    public Response redefinirSenha(@PathParam("id") Long id) {
        return Response.ok(service.redefinirSenhaSupervisor(id))
                .header("Cache-Control", "no-store")
                .build();
    }

    @DELETE
    @Path("/{id}")
    @Operation(summary = "Exclui o armazém/loja e seus usuários")
    public Response excluir(@PathParam("id") Long id) {
        service.excluir(id);
        return Response.noContent().build();
    }
}
