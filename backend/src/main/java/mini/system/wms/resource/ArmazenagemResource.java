package mini.system.wms.resource;

import java.util.List;
import java.util.UUID;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import mini.system.wms.security.ArmazemAutenticado;
import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.service.ArmazenagemService;
import mini.system.wms.service.OperacaoIdempotente;

@Path("/api/enderecos/armazenagem")
@Transactional
@OperacaoArmazem
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class ArmazenagemResource {
    private final ArmazenagemService armazenagem;
    private final OperacaoIdempotente idempotencia;
    private final ArmazemAutenticado autenticado;

    public ArmazenagemResource(ArmazenagemService armazenagem, OperacaoIdempotente idempotencia, ArmazemAutenticado autenticado) {
        this.armazenagem = armazenagem;
        this.idempotencia = idempotencia;
        this.autenticado = autenticado;
    }

    @GET
    public List<ArmazenagemService.Tarefa> listar(@DefaultValue("true") @QueryParam("pendentes") boolean pendentes,
            @QueryParam("pagina") @DefaultValue("0") @Min(0) @Max(42949672) int pagina) {
        return armazenagem.listar(pendentes, pagina);
    }

    @PUT @Path("/{id}/destino")
    public ArmazenagemService.Tarefa atribuir(@PathParam("id") long id, @NotNull @Valid ArmazenagemService.Destino dados) {
        return armazenagem.atribuir(id, dados.enderecoId());
    }

    @POST @Path("/{id}/concluir")
    public Object concluir(@PathParam("id") long id, @NotNull @Valid ArmazenagemService.Etiqueta dados,
            @HeaderParam("Idempotency-Key") UUID chave) {
        return idempotencia.executar(chave, List.of("armazenagem-concluir", autenticado.exigirUsuario().id, id, dados),
                () -> armazenagem.concluir(id, dados.endereco()));
    }

    @POST @Path("/{id}/cancelar")
    public ArmazenagemService.Tarefa cancelar(@PathParam("id") long id, @NotNull @Valid ArmazenagemService.Cancelamento dados) {
        return armazenagem.cancelar(id, dados.motivo());
    }
}
