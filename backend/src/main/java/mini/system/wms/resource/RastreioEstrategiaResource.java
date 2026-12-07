package mini.system.wms.resource;

import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.service.RastreioSequencialService;
import mini.system.wms.service.RastreioSequencialService.Configuracao;

@OperacaoArmazem
@Transactional
@Path("/api/estrategias/rastreio")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class RastreioEstrategiaResource {
    private final RastreioSequencialService service;

    public RastreioEstrategiaResource(RastreioSequencialService service) {
        this.service = service;
    }

    @GET
    public Configuracao consultar() { return service.consultar(); }

    @PUT
    public Configuracao salvar(@Valid @NotNull Configuracao dados) { return service.salvar(dados); }
}
