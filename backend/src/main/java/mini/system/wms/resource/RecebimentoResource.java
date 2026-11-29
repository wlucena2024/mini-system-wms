package mini.system.wms.resource;

import java.net.URI;
import java.util.List;

import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import mini.system.wms.security.OperacaoArmazem;
import mini.system.wms.security.ArmazemAutenticado;
import mini.system.wms.api.dto.auth.LoginRequest;
import mini.system.wms.service.AuthService;
import mini.system.wms.api.dto.recebimento.CadastroRecebimentoRequest;
import mini.system.wms.api.dto.recebimento.RecebimentoResponse;
import mini.system.wms.service.RecebimentoService;
import mini.system.wms.service.EstrategiaService;
import mini.system.wms.exception.AcessoNegadoException;
import mini.system.wms.exception.BusinessException;

/**
 * Endpoints de recebimento (entrada de mercadoria) com ações de confirmar e
 * cancelar.
 */
@Transactional
@OperacaoArmazem
@Path("/api/recebimentos")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Tag(name = "Recebimentos")
public class RecebimentoResource {

    private final RecebimentoService service;

    private final AuthService authService;
    private final ArmazemAutenticado armazemAutenticado;
    private final EstrategiaService estrategias;

    public RecebimentoResource(RecebimentoService service, AuthService authService,
            ArmazemAutenticado armazemAutenticado, EstrategiaService estrategias) {
        this.service = service;
        this.authService = authService;
        this.armazemAutenticado = armazemAutenticado;
        this.estrategias = estrategias;
    }

    public record ColetorStatus(boolean ativo) {}

    public record ConferirItem(
            @NotNull @Pattern(regexp = "[0-9]{1,32}", message = "Informe um código de barras numérico de até 32 dígitos.") String ean13,
            @Min(-1) @Max(1) int variacao) {}

    @GET
    @Path("/coletor")
    public ColetorStatus coletor() {
        return new ColetorStatus(estrategias.coletorRecebimentoAtivo());
    }

    @POST
    @Path("/{id}/coletor/conferir")
    public RecebimentoResponse conferir(@PathParam("id") Long id, @NotNull @Valid ConferirItem request) {
        exigirColetorAtivo();
        if (request.variacao() == 0) throw new BusinessException("Informe uma leitura ou um desfazimento.");
        return RecebimentoResponse.from(service.conferir(id, request.ean13(), request.variacao()));
    }

    @POST
    @Path("/{id}/coletor/concluir")
    public RecebimentoResponse concluirColetor(@PathParam("id") Long id) {
        exigirColetorAtivo();
        return RecebimentoResponse.from(service.concluirColetor(id));
    }

    @POST
    @Path("/{id}/coletor/desfazer/{produtoId}")
    public RecebimentoResponse desfazerLeitura(@PathParam("id") Long id, @PathParam("produtoId") Long produtoId) {
        exigirColetorAtivo();
        return RecebimentoResponse.from(service.desfazerLeitura(id, produtoId));
    }

    private void exigirColetorAtivo() {
        if (!estrategias.coletorRecebimentoAtivo()) {
            throw new AcessoNegadoException("Ative o coletor de recebimento nas estratégias da unidade.");
        }
    }

    @GET
    public List<RecebimentoResponse> listar() {
        return service.listar().stream().map(RecebimentoResponse::from).toList();
    }

    @GET
    @Path("/{id}")
    public RecebimentoResponse get(@PathParam("id") Long id) {
        return RecebimentoResponse.from(service.get(id));
    }

    @POST
    @Operation(summary = "Cria um recebimento (auto-confirma se a estratégia estiver ativa)")
    public Response criar(@Valid CadastroRecebimentoRequest request) {
        RecebimentoResponse response = RecebimentoResponse.from(service.criar(request));
        return Response.created(URI.create("/api/recebimentos/" + response.id())).entity(response).build();
    }

    @POST
    @Path("/{id}/confirmar")
    @Operation(summary = "Confirma o recebimento: gera ENTRADA e eleva o saldo físico")
    public RecebimentoResponse confirmar(@PathParam("id") Long id) {
        return RecebimentoResponse.from(service.confirmar(id));
    }

    @POST
    @Path("/{id}/cancelar")
    @Operation(summary = "Cancela um recebimento em rascunho")
    public RecebimentoResponse cancelar(@PathParam("id") Long id) {
        return RecebimentoResponse.from(service.cancelar(id));
    }
    @PUT
    @Path("/{id}")
    public RecebimentoResponse editar(@PathParam("id") Long id, @Valid CadastroRecebimentoRequest request) {
        return RecebimentoResponse.from(service.editar(id, request));
    }

    @POST
    @Path("/{id}/reabrir")
    public RecebimentoResponse reabrir(@PathParam("id") Long id, @NotNull @Valid LoginRequest request) {
        String autorizacao = authService.autorizarReabertura(request, armazemAutenticado.exigirUsuario());
        return RecebimentoResponse.from(service.reabrir(id, autorizacao));
    }
}
