package mini.system.wms.resource;

import java.util.List;
import java.util.UUID;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;

import mini.system.wms.exception.AcessoNegadoException;
import mini.system.wms.security.ArmazemAutenticado;
import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.service.LoteEstoqueService;
import mini.system.wms.service.MovimentacaoEstoqueService;
import mini.system.wms.service.OperacaoIdempotente;

@OperacaoArmazem
@Transactional
@Path("/api/lotes")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class LoteEstoqueResource {
    private final LoteEstoqueService lotes;
    private final MovimentacaoEstoqueService estoque;
    private final ArmazemAutenticado autenticado;
    private final OperacaoIdempotente idempotencia;

    public LoteEstoqueResource(LoteEstoqueService lotes, MovimentacaoEstoqueService estoque,
            ArmazemAutenticado autenticado, OperacaoIdempotente idempotencia) {
        this.lotes = lotes;
        this.estoque = estoque;
        this.autenticado = autenticado;
        this.idempotencia = idempotencia;
    }

    @GET
    public List<LoteEstoqueService.Saldo> listar(@QueryParam("produtoId") Long produtoId,
            @QueryParam("pagina") @DefaultValue("0") int pagina,
            @QueryParam("incluirZerados") @DefaultValue("false") boolean incluirZerados) {
        return lotes.listar(produtoId, pagina, incluirZerados);
    }

    @GET
    @Path("/{saldoId}")
    public LoteEstoqueService.Saldo consultar(@PathParam("saldoId") long saldoId) {
        return lotes.consultarSaldo(saldoId);
    }

    @GET
    @Path("/historico")
    public List<LoteEstoqueService.Movimento> historico(@QueryParam("pagina") @DefaultValue("0") int pagina) {
        return lotes.historico(pagina);
    }

    @POST
    @Path("/movimentar")
    public Object mover(@NotNull @Valid LoteEstoqueService.Mover request, @HeaderParam("Idempotency-Key") UUID chave) {
        return idempotencia.executar(chave, List.of("mover-lote", request), () -> {
            lotes.mover(request);
            return true;
        });
    }

    @POST
    @Path("/baixar")
    public Object baixar(@NotNull @Valid LoteEstoqueService.Baixa request, @HeaderParam("Idempotency-Key") UUID chave) {
        if (!autenticado.ehSupervisor()) throw new AcessoNegadoException("Baixa de lote exclusiva do supervisor.");
        return idempotencia.executar(chave, List.of("baixar-lote", request), () -> {
            estoque.baixarLote(request);
            return true;
        });
    }
}