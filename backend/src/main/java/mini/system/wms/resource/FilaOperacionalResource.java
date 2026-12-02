package mini.system.wms.resource;

import java.util.List;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.service.FilaOperacionalService;

@OperacaoArmazem
@Transactional
@Path("/api/fila-operacional")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class FilaOperacionalResource {
    private final FilaOperacionalService fila;
    public FilaOperacionalResource(FilaOperacionalService fila) { this.fila = fila; }

    @GET
    public List<FilaOperacionalService.Tarefa> listar(@QueryParam("minhas") boolean minhas) {
        return fila.listar(minhas);
    }

    @GET
    @Path("/responsaveis")
    public List<FilaOperacionalService.Responsavel> responsaveis() { return fila.responsaveis(); }

    @PUT
    @Path("/{pedido}/{etapa}")
    public void atribuir(@PathParam("pedido") long pedido, @PathParam("etapa") FilaOperacionalService.Etapa etapa,
            @Valid @NotNull FilaOperacionalService.Atribuicao atribuicao) {
        fila.atribuir(pedido, etapa, atribuicao);
    }
}