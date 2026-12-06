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
import mini.system.wms.service.OndaSeparacaoService;
import mini.system.wms.service.OperacaoIdempotente;

@Path("/api/expedicoes/ondas")
@Transactional
@OperacaoArmazem
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public class OndaSeparacaoResource {
    private final OndaSeparacaoService ondas;
    private final OperacaoIdempotente idempotencia;
    private final ArmazemAutenticado autenticado;

    public OndaSeparacaoResource(OndaSeparacaoService ondas, OperacaoIdempotente idempotencia, ArmazemAutenticado autenticado) {
        this.ondas = ondas;
        this.idempotencia = idempotencia;
        this.autenticado = autenticado;
    }

    @GET public List<OndaSeparacaoService.Resumo> listar(
            @QueryParam("pagina") @DefaultValue("0") @Min(0) @Max(42949672) int pagina) {
        return ondas.listar(pagina);
    }
    @GET @Path("/elegiveis") public List<OndaSeparacaoService.PedidoElegivel> elegiveis() { return ondas.elegiveis(); }
    @GET @Path("/{id}") public OndaSeparacaoService.Detalhe consultar(@PathParam("id") long id) { return ondas.consultar(id); }

    @POST
    public Object criar(@NotNull @Valid OndaSeparacaoService.Cadastro dados, @HeaderParam("Idempotency-Key") UUID chave) {
        if (!autenticado.ehSupervisor()) throw new mini.system.wms.exception.AcessoNegadoException("A gestão da onda exige um supervisor.");
        return idempotencia.executar(chave, List.of("criar-onda", autenticado.exigirUsuario().id, dados), () -> ondas.criar(dados));
    }

    @POST @Path("/{id}/ler")
    public Object ler(@PathParam("id") long id, @NotNull @Valid OndaSeparacaoService.Leitura dados,
            @HeaderParam("Idempotency-Key") UUID chave) {
        return idempotencia.executar(chave, List.of("ler-onda", autenticado.exigirUsuario().id, id, dados),
                () -> ondas.ler(id, dados));
    }

    @POST @Path("/{id}/pedidos/{pedido}/concluir") @Consumes(MediaType.WILDCARD)
    public OndaSeparacaoService.Ordem concluir(@PathParam("id") long id, @PathParam("pedido") long pedido) {
        return ondas.concluirPedido(id, pedido);
    }
    @POST @Path("/{id}/encerrar") @Consumes(MediaType.WILDCARD)
    public OndaSeparacaoService.Resumo encerrar(@PathParam("id") long id) { return ondas.encerrar(id, false); }
    @POST @Path("/{id}/cancelar") @Consumes(MediaType.WILDCARD)
    public OndaSeparacaoService.Resumo cancelar(@PathParam("id") long id) { return ondas.encerrar(id, true); }
}
