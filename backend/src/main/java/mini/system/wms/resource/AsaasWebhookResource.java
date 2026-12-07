package mini.system.wms.resource;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import mini.system.wms.service.LicencasService;

@Path("/api/webhooks/asaas")
@Consumes(MediaType.APPLICATION_JSON)
public class AsaasWebhookResource {
    private final LicencasService licencas;

    public AsaasWebhookResource(LicencasService licencas) {
        this.licencas = licencas;
    }

    @POST
    public Response receber(@HeaderParam("asaas-access-token") String token, @NotNull JsonNode corpo) {
        licencas.webhook(token, corpo);
        return Response.ok().build();
    }
}
