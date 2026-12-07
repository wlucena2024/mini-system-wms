package mini.system.wms.resource;

import java.math.BigDecimal;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import mini.system.wms.service.LicencasService;
import mini.system.wms.service.LicencasRegistro.Compra;
import mini.system.wms.service.LicencasRegistro.Saque;

@Path("/api/admin/licencas")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public class LicencasAdminResource {
    public record PrecoRequest(@NotNull @DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal precoUnitario) {}
    public record LimiteRequest(@Min(1) @Max(1000000000) int contratadas) {}
    public record SaqueRequest(@NotNull UUID id,
            @NotNull @DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal valor,
            @NotBlank @Pattern(regexp = "CORPORATIVO|PESSOAL") String destino, @NotBlank @Size(max = 72) String senha) {}

    private final LicencasService licencas;

    public LicencasAdminResource(LicencasService licencas) {
        this.licencas = licencas;
    }

    @GET
    public LicencasService.Caixa caixa() {
        return licencas.caixa();
    }

    @GET
    @Path("/saldo")
    public LicencasService.Saldo saldo() {
        return licencas.saldo();
    }

    @PUT
    @Path("/preco")
    public LicencasService.Caixa preco(@NotNull @Valid PrecoRequest request) {
        return licencas.alterarPreco(request.precoUnitario());
    }

    @GET
    @Path("/unidades/{id}")
    public LicencasService.PainelUnidade unidade(@PathParam("id") long id) {
        return licencas.unidadeAdmin(id);
    }

    @PUT
    @Path("/unidades/{id}")
    public LicencasService.PainelUnidade limite(@PathParam("id") long id, @NotNull @Valid LimiteRequest request) {
        return licencas.alterarLimite(id, request.contratadas());
    }

    @POST
    @Path("/compras/{id}/consultar")
    public Compra consultarCompra(@PathParam("id") UUID id) {
        return licencas.consultarCompra(id, true);
    }

    @POST
    @Path("/saques")
    public Saque sacar(@NotNull @Valid SaqueRequest request) {
        return licencas.sacar(request.id(), request.valor(), request.destino(), request.senha());
    }

    @POST
    @Path("/saques/{id}/consultar")
    public Saque consultarSaque(@PathParam("id") UUID id) {
        return licencas.consultarSaque(id);
    }
}
