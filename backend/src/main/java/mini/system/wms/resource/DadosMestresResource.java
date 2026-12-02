package mini.system.wms.resource;

import java.util.List;
import java.util.UUID;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.service.DadosMestresService;
import mini.system.wms.service.DadosMestresService.Cadastro;
import mini.system.wms.service.DadosMestresService.Entidade;
import mini.system.wms.service.DadosMestresService.Papel;
import mini.system.wms.service.OperacaoIdempotente;

@Path("/api/catalogo/dados-mestres")
@OperacaoArmazem
@Transactional
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public class DadosMestresResource {
    private final DadosMestresService service;
    private final OperacaoIdempotente idempotencia;

    public DadosMestresResource(DadosMestresService service, OperacaoIdempotente idempotencia) {
        this.service = service;
        this.idempotencia = idempotencia;
    }

    @GET
    public List<Entidade> listar(@QueryParam("papel") Papel papel, @QueryParam("busca") String busca,
            @QueryParam("pagina") @DefaultValue("0") int pagina) {
        return service.listar(papel, busca, pagina);
    }

    @GET @Path("/{id}")
    public Entidade consultar(@PathParam("id") long id) { return service.consultar(id); }

    @POST
    public Response criar(@NotNull @Valid Cadastro dados, @HeaderParam("Idempotency-Key") UUID chave) {
        Object entidade = idempotencia.executar(chave, List.of("criar-entidade", dados), () -> service.salvar(null, dados));
        return Response.status(201).entity(entidade).build();
    }

    @PUT @Path("/{id}")
    public Entidade editar(@PathParam("id") long id, @NotNull @Valid Cadastro dados) {
        return service.salvar(id, dados);
    }
}
