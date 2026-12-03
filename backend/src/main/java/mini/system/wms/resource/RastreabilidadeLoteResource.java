package mini.system.wms.resource;

import java.util.List;
import java.util.UUID;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.service.OperacaoIdempotente;
import mini.system.wms.service.RastreabilidadeLoteService;
import mini.system.wms.service.RealocacaoReservaLoteService;
import mini.system.wms.api.dto.PaginaConsulta;
import mini.system.wms.service.RastreabilidadeLoteService.*;

@Path("/api/lotes/rastreabilidade")
@OperacaoArmazem
@Transactional
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class RastreabilidadeLoteResource {
    private final RastreabilidadeLoteService servico;
    private final OperacaoIdempotente idempotencia;
    private final RealocacaoReservaLoteService realocacao;

    public RastreabilidadeLoteResource(RastreabilidadeLoteService servico, OperacaoIdempotente idempotencia,
            RealocacaoReservaLoteService realocacao) {
        this.servico = servico;
        this.idempotencia = idempotencia;
        this.realocacao = realocacao;
    }
    @GET public List<Lote> listar(@QueryParam("sku") String sku, @QueryParam("codigo") String codigo,
            @QueryParam("bloqueados") @DefaultValue("false") boolean bloqueados, @QueryParam("pagina") @DefaultValue("0") int pagina) {
        return servico.listar(sku, codigo, bloqueados, pagina);
    }
    @GET @Path("/{id}") public Detalhe consultar(@PathParam("id") long id,
            @QueryParam("pagina") @DefaultValue("0") int pagina) { return servico.consultar(id, pagina); }

    @GET @Path("/{id}/realocacoes")
    public PaginaConsulta<RealocacaoReservaLoteService.Registro> historicoRealocacao(@PathParam("id") long id,
            @QueryParam("pagina") @DefaultValue("0") int pagina) {
        return realocacao.historico(id, pagina);
    }

    @GET @Path("/{id}/reservas/{pedido}/realocacao")
    public RealocacaoReservaLoteService.Previa preverRealocacao(@PathParam("id") long id, @PathParam("pedido") long pedido) {
        return realocacao.previa(id, pedido);
    }

    @POST @Path("/{id}/reservas/{pedido}/realocacao")
    public Object realocar(@PathParam("id") long id, @PathParam("pedido") long pedido,
            @NotNull @Valid RealocacaoReservaLoteService.Solicitar dados, @HeaderParam("Idempotency-Key") UUID chave) {
        return idempotencia.executar(chave, List.of("realocar-reserva-lote", id, pedido, dados),
                () -> realocacao.realocar(id, pedido, dados));
    }

    @POST @Path("/{id}/decidir")
    public Object decidir(@PathParam("id") long id, @NotNull @Valid Decisao decisao,
            @HeaderParam("Idempotency-Key") UUID chave) {
        return idempotencia.executar(chave, List.of("decisao-lote", id, decisao), () -> servico.decidir(id, decisao));
    }
}
