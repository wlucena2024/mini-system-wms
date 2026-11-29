package mini.system.wms.resource;

import jakarta.transaction.Transactional;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.service.EstrategiaService;

@Transactional
@OperacaoArmazem
@Path("/api/dashboard")
@Produces(MediaType.APPLICATION_JSON)
public class DashboardResource {
    public record Periodo(int diasSemanaDashboard) {}

    private final EstrategiaService estrategias;

    public DashboardResource(EstrategiaService estrategias) {
        this.estrategias = estrategias;
    }

    @GET
    @Path("/periodo")
    public Periodo periodo() {
        return new Periodo(estrategias.getPedido().diasSemanaDashboard);
    }
}
