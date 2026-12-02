package mini.system.wms.resource;

import java.io.IOException;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import mini.system.wms.security.RotaUnidade;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.openapi.annotations.Operation;

@Path("/api/integracao/v1/swagger.json")
@Produces(MediaType.APPLICATION_JSON)
public class IntegracaoDocumentacaoResource {
    private final ObjectMapper json;
    private final RotaUnidade unidade;

    public IntegracaoDocumentacaoResource(ObjectMapper json, RotaUnidade unidade) {
        this.json = json;
        this.unidade = unidade;
    }

    @GET
    @Operation(hidden = true)
    public byte[] contrato() throws IOException {
        try (var arquivo = getClass().getResourceAsStream("/integracao/swagger.json")) {
            if (arquivo == null) {
                throw new IllegalStateException("Contrato OpenAPI das integrações indisponível.");
            }
            if (unidade.slug() == null) return arquivo.readAllBytes();
            ObjectNode contrato = (ObjectNode) json.readTree(arquivo);
            contrato.putArray("servers").addObject()
                    .put("url", "/api/" + unidade.slug() + "/integracoes/v1")
                    .put("description", "API de integração desta unidade");
            return json.writeValueAsBytes(contrato);
        }
    }
}
