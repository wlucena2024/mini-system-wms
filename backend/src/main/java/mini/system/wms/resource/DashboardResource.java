package mini.system.wms.resource;

import java.time.LocalDate;
import java.util.List;

import jakarta.transaction.Transactional;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.service.DashboardService;
import mini.system.wms.service.EstrategiaService;

@Transactional
@OperacaoArmazem
@Path("/api/dashboard")
@Produces(MediaType.APPLICATION_JSON)
public class DashboardResource {
    public record Periodo(int diasSemanaDashboard) {}

    private final EstrategiaService estrategias;

    private final DashboardService dashboard;

    public DashboardResource(EstrategiaService estrategias, DashboardService dashboard) {
        this.estrategias = estrategias;
        this.dashboard = dashboard;
    }

    @GET
    @Path("/periodo")
    public Periodo periodo() {
        return new Periodo(estrategias.getPedido().diasSemanaDashboard);
    }

    @GET
    @Path("/pedidos")
    public DashboardService.Tracking tracking() {
        return dashboard.tracking();
    }

    @GET
    @Path("/pedidos/{grupo}")
    public DashboardService.PaginaPedidos pedidos(@PathParam("grupo") DashboardService.GrupoPedido grupo,
            @QueryParam("pagina") @DefaultValue("0") int pagina) {
        return dashboard.pedidos(grupo, pagina);
    }

    @GET
    @Path("/estoque")
    public DashboardService.Estoque estoque() {
        return dashboard.estoque();
    }

    @GET
    @Path("/operacional")
    public List<DashboardService.Desempenho> operacional(@QueryParam("inicio") LocalDate inicio,
            @QueryParam("fim") LocalDate fim) {
        return dashboard.operacional(inicio, fim);
    }
}
