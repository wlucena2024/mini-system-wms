package mini.system.wms.resource;

import java.io.IOException;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.openapi.annotations.Operation;

@Path("/api/integracao/v1/swagger.json")
@Produces(MediaType.APPLICATION_JSON)
public class IntegracaoDocumentacaoResource {

    @GET
    @Operation(hidden = true)
    public byte[] contrato() throws IOException {
        try (var arquivo = getClass().getResourceAsStream("/integracao/swagger.json")) {
            if (arquivo == null) {
                throw new IllegalStateException("Contrato OpenAPI das integrações indisponível.");
            }
            return arquivo.readAllBytes();
        }
    }
}
