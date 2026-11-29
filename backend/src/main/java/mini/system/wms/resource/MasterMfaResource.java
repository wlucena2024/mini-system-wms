package mini.system.wms.resource;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import mini.system.wms.service.MasterMfaService;

@Path("/api/auth/admin/mfa")
@Produces(MediaType.APPLICATION_JSON)
public class MasterMfaResource {
    public record CodigoRequest(@NotBlank @Size(max = 32) String codigo) {}

    private final MasterMfaService mfa;

    public MasterMfaResource(MasterMfaService mfa) {
        this.mfa = mfa;
    }

    @POST
    @Path("/preparar")
    public Response preparar(@HeaderParam(HttpHeaders.AUTHORIZATION) String authorization) {
        return Response.ok(mfa.preparar(authorization)).header("Cache-Control", "no-store").build();
    }

    @POST
    @Path("/verificar")
    @Consumes(MediaType.APPLICATION_JSON)
    public Response verificar(@HeaderParam(HttpHeaders.AUTHORIZATION) String authorization,
            @NotNull @Valid CodigoRequest request) {
        return Response.ok(mfa.confirmar(authorization, request.codigo())).header("Cache-Control", "no-store").build();
    }
}
