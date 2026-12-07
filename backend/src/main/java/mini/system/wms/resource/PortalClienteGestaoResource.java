package mini.system.wms.resource;

import jakarta.transaction.Transactional;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.service.PortalClienteAcesso;

@OperacaoArmazem
@Transactional
@Path("/api/catalogo/dados-mestres/{cliente}/portal")
@Produces(MediaType.APPLICATION_JSON)
public class PortalClienteGestaoResource {
    private final PortalClienteAcesso acesso;
    public PortalClienteGestaoResource(PortalClienteAcesso acesso) { this.acesso = acesso; }

    @GET
    public PortalClienteAcesso.Situacao consultar(@PathParam("cliente") long cliente) { return acesso.situacao(cliente); }

    @POST
    public Response gerar(@PathParam("cliente") long cliente) {
        return Response.ok(acesso.emitir(cliente)).header("Cache-Control", "no-store").build();
    }

    @DELETE
    public void revogar(@PathParam("cliente") long cliente) { acesso.revogar(cliente); }
}
