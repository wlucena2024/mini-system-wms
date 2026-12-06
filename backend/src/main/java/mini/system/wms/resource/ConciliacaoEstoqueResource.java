package mini.system.wms.resource;

import jakarta.transaction.Transactional;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.service.ConciliacaoEstoqueService;

@Path("/api/estoque/conciliacao")
@OperacaoArmazem
@Transactional
@Consumes("text/csv")
@Produces(MediaType.APPLICATION_JSON)
public class ConciliacaoEstoqueResource {
    private final ConciliacaoEstoqueService conciliacao;

    public ConciliacaoEstoqueResource(ConciliacaoEstoqueService conciliacao) {
        this.conciliacao = conciliacao;
    }

    @POST
    public ConciliacaoEstoqueService.Resultado comparar(String csv) {
        return conciliacao.comparar(csv);
    }
}
