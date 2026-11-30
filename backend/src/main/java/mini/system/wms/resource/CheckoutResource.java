package mini.system.wms.resource;

import java.util.List;
import java.util.UUID;

import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import mini.system.wms.api.dto.expedicao.CheckoutResponse;
import mini.system.wms.api.dto.expedicao.ColetorSaidaResponse.Documento;
import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.service.CheckoutService;
import mini.system.wms.service.OperacaoIdempotente;

@Transactional
@OperacaoArmazem
@Path("/api/expedicoes/checkout")
@Produces(MediaType.APPLICATION_JSON)
public class CheckoutResource {
    private final CheckoutService checkout;
    private final OperacaoIdempotente idempotencia;

    public CheckoutResource(CheckoutService checkout, OperacaoIdempotente idempotencia) {
        this.checkout = checkout;
        this.idempotencia = idempotencia;
    }

    public record Leitura(@NotNull @Pattern(regexp = "[0-9]{1,32}") String codigo,
            @Positive Integer embalagens) {}

    public record LeituraVolume(@NotNull @Pattern(regexp = "[0-9]{1,32}") String codigo,
            @Positive Integer embalagens, Long volumeId, @NotNull CheckoutService.ModoLeitura modo) {}

    @POST
    @Path("/{pedido}/ler")
    @Consumes(MediaType.APPLICATION_JSON)
    public Object ler(@PathParam("pedido") Long pedido, @HeaderParam("Idempotency-Key") UUID chave,
            @NotNull @Valid LeituraVolume leitura) {
        int embalagens = leitura.embalagens() == null ? 1 : leitura.embalagens();
        return idempotencia.executar(chave, List.of("ler-checkout", pedido, leitura), () ->
                checkout.lerProduto(pedido, leitura.volumeId(), leitura.codigo(), embalagens, leitura.modo()));
    }

    @GET
    public List<Documento> listar() {
        return checkout.listar();
    }

    @GET
    @Path("/{pedido}")
    public CheckoutResponse consultar(@PathParam("pedido") Long pedido) {
        return checkout.consultar(pedido);
    }

    @POST
    @Path("/{pedido}/volumes")
    public Object criar(@PathParam("pedido") Long pedido, @HeaderParam("Idempotency-Key") UUID chave) {
        return idempotencia.executar(chave, List.of("novo-volume", pedido), () -> checkout.criarVolume(pedido));
    }

    @POST
    @Path("/{pedido}/volumes/{volume}/itens")
    @Consumes(MediaType.APPLICATION_JSON)
    public Object embalar(@PathParam("pedido") Long pedido, @PathParam("volume") Long volume,
            @HeaderParam("Idempotency-Key") UUID chave, @NotNull @Valid Leitura leitura) {
        int embalagens = leitura.embalagens() == null ? 1 : leitura.embalagens();
        return idempotencia.executar(chave, List.of("embalar", pedido, volume, leitura),
                () -> checkout.embalar(pedido, volume, leitura.codigo(), embalagens));
    }

    @DELETE
    @Path("/{pedido}/volumes/{volume}/itens/{produto}")
    public CheckoutResponse retirar(@PathParam("pedido") Long pedido, @PathParam("volume") Long volume,
            @PathParam("produto") Long produto) {
        return checkout.retirarProduto(pedido, volume, produto);
    }

    @DELETE
    @Path("/{pedido}/volumes/{volume}")
    public CheckoutResponse excluir(@PathParam("pedido") Long pedido, @PathParam("volume") Long volume) {
        return checkout.excluirVolume(pedido, volume);
    }

    @POST
    @Path("/{pedido}/concluir")
    public CheckoutResponse concluir(@PathParam("pedido") Long pedido) {
        return checkout.concluir(pedido);
    }

    @POST
    @Path("/{pedido}/reabrir")
    public CheckoutResponse reabrir(@PathParam("pedido") Long pedido) {
        return checkout.reabrir(pedido);
    }
}
