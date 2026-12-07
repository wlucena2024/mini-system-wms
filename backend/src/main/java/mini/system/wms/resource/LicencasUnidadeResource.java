package mini.system.wms.resource;

import java.math.BigDecimal;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import mini.system.wms.service.LicencasService;
import mini.system.wms.service.LicencasRegistro.Compra;

@Path("/api/usuarios/licencas")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public class LicencasUnidadeResource {
    public record CompraRequest(@NotNull UUID id, @Min(1) @Max(1000) int quantidade,
            @NotNull @DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal precoUnitario) {}

    private final LicencasService licencas;

    public LicencasUnidadeResource(LicencasService licencas) {
        this.licencas = licencas;
    }

    @GET
    public LicencasService.PainelUnidade listar() {
        return licencas.unidade();
    }

    @POST
    @Path("/compras")
    public Compra comprar(@NotNull @Valid CompraRequest request) {
        return licencas.comprar(request.id(), request.quantidade(), request.precoUnitario());
    }

    @POST
    @Path("/compras/{id}/consultar")
    public Compra consultar(@PathParam("id") UUID id) {
        return licencas.consultarCompra(id, false);
    }
}
