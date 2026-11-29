package mini.system.wms.resource;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

import mini.system.wms.service.AuditoriaAdminService;

@Path("/api/admin/historico")
@Produces(MediaType.APPLICATION_JSON)
public class AuditoriaAdminResource {
    private final AuditoriaAdminService auditoria;

    public AuditoriaAdminResource(AuditoriaAdminService auditoria) {
        this.auditoria = auditoria;
    }

    @GET
    public AuditoriaAdminService.Pagina listar(@QueryParam("antesDe") Long antesDe, @QueryParam("unidadeId") Long unidadeId) {
        return auditoria.listar(antesDe, unidadeId);
    }
}
