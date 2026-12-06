package mini.system.wms.resource;

import java.net.URI;
import java.util.UUID;
import java.util.List;

import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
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
import mini.system.wms.service.ImportacaoNfeService;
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
    @jakarta.inject.Inject
    mini.system.wms.service.OperacaoIdempotente idempotencia;
    @jakarta.inject.Inject mini.system.wms.security.RotaUnidade rotaUnidade;
    @jakarta.inject.Inject ImportacaoNfeService importacaoNfe;


    private final RecebimentoService service;

    private final AuthService authService;
    private final ArmazemAutenticado armazemAutenticado;

    public RecebimentoResource(RecebimentoService service, AuthService authService,
            ArmazemAutenticado armazemAutenticado) {
        this.service = service;
        this.authService = authService;
        this.armazemAutenticado = armazemAutenticado;
    }

    public record ColetorStatus(boolean ativo) {}

    public record ArquivoNfe(@NotNull @jakarta.validation.constraints.Size(max = 1048576) String xml) {}

    @POST @Path("/importar-nfe")
    public ImportacaoNfeService.Previa importarNfe(@NotNull @Valid ArquivoNfe arquivo) {
        return importacaoNfe.importar(arquivo.xml());
    }

    public record ConferirItem(
            @NotNull @Pattern(regexp = "[0-9]{1,32}", message = "Informe um código de barras numérico de até 32 dígitos.") String ean13,
            @Min(-1) @Max(1) int variacao, @jakarta.validation.constraints.Size(max = 60) String codigoLote) {}

    @GET
    @Path("/coletor")
    public ColetorStatus coletor() {
        return new ColetorStatus(service.coletorDisponivel());
    }

    @POST
    @Path("/{id}/coletor/conferir")
    public Object conferir(@PathParam("id") Long id, @NotNull @Valid ConferirItem request,
            @jakarta.ws.rs.HeaderParam("Idempotency-Key") java.util.UUID chave) {
        exigirColetorAtivo();
        if (request.variacao() == 0) throw new BusinessException("Informe uma leitura ou um desfazimento.");
        return idempotencia.executar(chave, List.of("recebimento", id, request), () ->
                RecebimentoResponse.from(service.conferir(id, request.ean13(), request.variacao(), request.codigoLote())));
    }

    @POST
    @Path("/{id}/coletor/concluir")
    public RecebimentoResponse concluirColetor(@PathParam("id") Long id) {
        exigirColetorAtivo();
        return RecebimentoResponse.from(service.concluirColetor(id));
    }

    @POST
    @Path("/{id}/coletor/desfazer/{produtoId}")
    public RecebimentoResponse desfazerLeitura(@PathParam("id") Long id, @PathParam("produtoId") Long produtoId,
            @jakarta.ws.rs.QueryParam("codigoLote") String codigoLote) {
        exigirColetorAtivo();
        return RecebimentoResponse.from(service.desfazerLeitura(id, produtoId, codigoLote));
    }

    private void exigirColetorAtivo() {
        if (!service.coletorDisponivel()) {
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
    @Operation(summary = "Cria um recebimento em rascunho")
    public Response criar(@NotNull @Valid CadastroRecebimentoRequest request, @HeaderParam("Idempotency-Key") UUID chave) {
        var resposta = idempotencia.executarComResposta(chave, List.of("criar-recebimento", request),
                () -> RecebimentoResponse.from(service.criar(request)));
        return Response.created(URI.create(rotaUnidade.caminho("/api/recebimentos") + "/" + resposta.get("id").asLong()))
                .entity(resposta).build();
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

    public record Divergencia(@NotNull java.util.Map<Long, Integer> quantidades,
            @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 160) String motivo) {}

    @POST
    @Path("/{id}/confirmar-divergencia")
    public RecebimentoResponse confirmarDivergencia(@PathParam("id") Long id, @NotNull @Valid Divergencia dados) {
        var usuario = armazemAutenticado.exigirUsuario();
        if (usuario.perfil != mini.system.wms.entity.enums.PerfilUsuario.SUPERVISOR) {
            throw new AcessoNegadoException("A divergência exige aprovação de um supervisor da unidade.");
        }
        return RecebimentoResponse.from(service.confirmarDivergencia(id, dados.quantidades(), dados.motivo(), usuario.login));
    }

    @POST
    @Path("/{id}/retomar")
    @Consumes(MediaType.WILDCARD)
    public RecebimentoResponse retomar(@PathParam("id") Long id) {
        return RecebimentoResponse.from(service.retomar(id));
    }
    @PUT
    @Path("/{id}")
    public RecebimentoResponse editar(@PathParam("id") Long id, @NotNull @Valid CadastroRecebimentoRequest request) {
        return RecebimentoResponse.from(service.editar(id, request));
    }

    @POST
    @Path("/{id}/reabrir")
    public RecebimentoResponse reabrir(@PathParam("id") Long id, @NotNull @Valid LoginRequest request) {
        String autorizacao = authService.autorizarReabertura(request, armazemAutenticado.exigirUsuario());
        return RecebimentoResponse.from(service.reabrir(id, autorizacao));
    }
}
