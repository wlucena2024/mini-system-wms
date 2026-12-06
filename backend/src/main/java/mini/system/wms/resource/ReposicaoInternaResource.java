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
import mini.system.wms.service.ReposicaoInternaService;
import mini.system.wms.service.OperacaoIdempotente;

@Path("/api/enderecos/reposicao-interna")
@Transactional
@OperacaoArmazem
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class ReposicaoInternaResource {
    private final ReposicaoInternaService reposicao;
    private final OperacaoIdempotente idempotencia;
    private final ArmazemAutenticado autenticado;

    public ReposicaoInternaResource(ReposicaoInternaService reposicao, OperacaoIdempotente idempotencia, ArmazemAutenticado autenticado) {
        this.reposicao = reposicao;
        this.idempotencia = idempotencia;
        this.autenticado = autenticado;
    }

    @GET public List<ReposicaoInternaService.Regra> listar(
            @QueryParam("pagina") @DefaultValue("0") @Min(0) @Max(42949672) int pagina) {
        return reposicao.listar(pagina);
    }

    @POST public ReposicaoInternaService.Regra salvar(@NotNull @Valid ReposicaoInternaService.Cadastro dados) {
        return reposicao.salvar(dados);
    }

    @DELETE @Path("/{id}") public void excluir(@PathParam("id") long id) { reposicao.excluir(id); }

    @POST @Path("/{id}/repor")
    public Object repor(@PathParam("id") long id, @NotNull @Valid ReposicaoInternaService.Execucao dados,
            @HeaderParam("Idempotency-Key") UUID chave) {
        return idempotencia.executar(chave, List.of("reposicao-interna", autenticado.exigirUsuario().id, id, dados),
                () -> reposicao.repor(id, dados));
    }
}
