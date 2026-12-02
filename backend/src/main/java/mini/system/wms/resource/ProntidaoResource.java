package mini.system.wms.resource;

import java.util.Map;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import mini.system.wms.service.VerificacaoBanco;

@Path("/q/health")
@Produces(MediaType.APPLICATION_JSON)
public class ProntidaoResource {
    private final VerificacaoBanco banco;

    public ProntidaoResource(VerificacaoBanco banco) {
        this.banco = banco;
    }

    @GET
    public Response vive() {
        return resposta(true);
    }

    @GET
    @Path("/ready")
    public Response pronta() {
        return resposta(banco.verificar());
    }

    private Response resposta(boolean disponivel) {
        return Response.status(disponivel ? 200 : 503)
                .header("Cache-Control", "no-store")
                .entity(Map.of("status", disponivel ? "UP" : "DOWN"))
                .build();
    }
}