package mini.system.wms.resource;

import java.util.List;
import java.util.UUID;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.service.CicloInventarioService;
import mini.system.wms.service.CicloInventarioService.*;
import mini.system.wms.service.OperacaoIdempotente;

@Path("/api/inventarios/ciclos")
@OperacaoArmazem
@Transactional
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public class CicloInventarioResource {
    public record Atribuicao(@Positive Long responsavelId) {}
    private final CicloInventarioService ciclos;
    private final OperacaoIdempotente idempotencia;

    public CicloInventarioResource(CicloInventarioService ciclos, OperacaoIdempotente idempotencia) {
        this.ciclos = ciclos;
        this.idempotencia = idempotencia;
    }

    @GET public List<Tarefa> listar(@QueryParam("pagina") @DefaultValue("0") int pagina) { return ciclos.listar(pagina); }
    @GET @Path("/{id}") public Tarefa consultar(@PathParam("id") long id) { return ciclos.consultar(id); }
    @GET @Path("/responsaveis") public List<Responsavel> responsaveis() { return ciclos.responsaveis(); }
    @GET @Path("/acuracidade") public List<Semana> acuracidade() { return ciclos.acuracidade(); }

    @POST public Response criar(@NotNull @Valid Cadastro dados, @HeaderParam("Idempotency-Key") UUID chave) {
        Object tarefa = idempotencia.executar(chave, List.of("ciclo-inventario", dados), () -> ciclos.criar(dados));
        return Response.status(201).entity(tarefa).build();
    }

    @PUT @Path("/{id}/responsavel")
    public Tarefa atribuir(@PathParam("id") long id, @NotNull @Valid Atribuicao dados) {
        return ciclos.atribuir(id, dados.responsavelId());
    }

    @POST @Path("/{id}/cancelar") @Consumes(MediaType.WILDCARD)
    public Tarefa cancelar(@PathParam("id") long id) { return ciclos.cancelar(id); }
}
