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
import mini.system.wms.service.OperacaoIdempotente;
import mini.system.wms.service.PrevisaoRecebimentoService;
import mini.system.wms.service.PrevisaoRecebimentoService.*;

@Path("/api/recebimentos/previsoes")
@OperacaoArmazem
@Transactional
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class PrevisaoRecebimentoResource {
    private final PrevisaoRecebimentoService previsoes;
    private final OperacaoIdempotente idempotencia;

    public PrevisaoRecebimentoResource(PrevisaoRecebimentoService previsoes, OperacaoIdempotente idempotencia) {
        this.previsoes = previsoes;
        this.idempotencia = idempotencia;
    }

    @GET
    public List<Resumo> listar(@QueryParam("busca") String busca, @QueryParam("pagina") @DefaultValue("0") int pagina) {
        return previsoes.listar(busca, pagina);
    }

    @GET @Path("/{id}")
    public Detalhe consultar(@PathParam("id") long id) { return previsoes.consultar(id); }

    @POST
    public Response criar(@NotNull @Valid Cadastro dados, @HeaderParam("Idempotency-Key") UUID chave) {
        Object retorno = idempotencia.executar(chave, List.of("previsao-recebimento", dados), () -> previsoes.criar(dados));
        return Response.status(201).entity(retorno).build();
    }

    @POST @Path("/{id}/decidir")
    public Detalhe decidir(@PathParam("id") long id, @NotNull @Valid Encerramento dados) {
        return previsoes.decidir(id, dados);
    }
}
