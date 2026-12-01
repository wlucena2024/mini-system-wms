package mini.system.wms.resource;

import java.net.URI;
import java.util.List;

import jakarta.transaction.Transactional;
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

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.security.ArmazemAutenticado;
import mini.system.wms.api.dto.auth.LoginRequest;
import mini.system.wms.service.AuthService;
import mini.system.wms.api.dto.expedicao.CadastroExpedicaoRequest;
import mini.system.wms.api.dto.expedicao.ExpedicaoResponse;
import mini.system.wms.api.dto.expedicao.FaturamentoRequest;
import mini.system.wms.api.dto.expedicao.EdicaoExpedicaoRequest;
import mini.system.wms.service.ExpedicaoService;

/**
 * Endpoints de expedição (1:1 com pedido) com ações de expedir e cancelar.
 */
@Transactional
@OperacaoArmazem
@Path("/api/expedicoes")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Tag(name = "Expedições")
public class ExpedicaoResource {

    private final ExpedicaoService service;

    private final AuthService authService;
    private final ArmazemAutenticado armazemAutenticado;

    public ExpedicaoResource(ExpedicaoService service, AuthService authService,
            ArmazemAutenticado armazemAutenticado) {
        this.service = service;
        this.authService = authService;
        this.armazemAutenticado = armazemAutenticado;
    }

    @POST
    @Operation(summary = "Cria uma expedição PENDENTE vinculada a um pedido")
    public Response criar(@Valid CadastroExpedicaoRequest request) {
        ExpedicaoResponse response = ExpedicaoResponse.from(service.criar(request));
        return Response.created(URI.create("/api/expedicoes/" + response.id())).entity(response).build();
    }

    @GET
    public List<ExpedicaoResponse> listar() {
        return service.listar().stream().map(ExpedicaoResponse::from).toList();
    }

    @GET
    @Path("/{id}")
    public ExpedicaoResponse get(@PathParam("id") Long id) {
        return ExpedicaoResponse.from(service.get(id));
    }

    @POST
    @Path("/{id}/expedir")
    @Operation(summary = "Expede o pedido e consome a reserva ativa, se houver")
    public ExpedicaoResponse expedir(@PathParam("id") Long id) {
        return ExpedicaoResponse.from(service.expedir(id));
    }

    @POST
    @Path("/{id}/faturamento")
    public ExpedicaoResponse faturar(@PathParam("id") Long id, @NotNull @Valid FaturamentoRequest request) {
        return ExpedicaoResponse.from(service.faturar(id, request));
    }

    @POST
    @Path("/{id}/cancelar")
    @Operation(summary = "Cancela uma expedição pendente")
    public ExpedicaoResponse cancelar(@PathParam("id") Long id) {
        return ExpedicaoResponse.from(service.cancelar(id));
    }

    @POST
    @Path("/{id}/retomar")
    @Consumes(MediaType.WILDCARD)
    public ExpedicaoResponse retomar(@PathParam("id") Long id) {
        return ExpedicaoResponse.from(service.retomar(id));
    }
    @PUT
    @Path("/{id}")
    public ExpedicaoResponse editar(@PathParam("id") Long id, @Valid EdicaoExpedicaoRequest request) {
        return ExpedicaoResponse.from(service.editar(id, request));
    }

    @POST
    @Path("/{id}/reabrir")
    public ExpedicaoResponse reabrir(@PathParam("id") Long id, @NotNull @Valid LoginRequest request) {
        String autorizacao = authService.autorizarReabertura(request, armazemAutenticado.exigirUsuario());
        return ExpedicaoResponse.from(service.reabrir(id, autorizacao));
    }
}
