package mini.system.wms.resource;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import mini.system.wms.api.dto.auth.LoginRequest;
import mini.system.wms.api.dto.auth.AlterarSenhaRequest;
import mini.system.wms.api.dto.auth.LoginResponse;
import mini.system.wms.api.dto.auth.UsuarioLogadoResponse;
import mini.system.wms.service.AuthService;

/** Endpoints de autenticação (login de armazém/loja, login do administrador e sessão atual). */
@Path("/api/auth")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Tag(name = "Autenticação")
public class AuthResource {

    private final AuthService service;
    @jakarta.inject.Inject mini.system.wms.security.RotaUnidade rotaUnidade;

    public AuthResource(AuthService service) {
        this.service = service;
    }

    @POST
    @Path("/login")
    @Operation(summary = "Login de usuários de armazém/loja (supervisor e operadores)")
    public LoginResponse login(@NotNull @Valid LoginRequest request) {
        return service.login(request, false, rotaUnidade.slug());
    }

    @POST
    @Path("/admin/login")
    @Operation(summary = "Login do administrador geral")
    public LoginResponse loginAdmin(@NotNull @Valid LoginRequest request) {
        return service.login(request, true);
    }

    @POST
    @Path("/alterar-senha")
    public LoginResponse alterarSenha(@HeaderParam("Authorization") String authorization,
            @NotNull @Valid AlterarSenhaRequest request) {
        return service.alterarSenhaObrigatoria(authorization, request.novaSenha());
    }

    @GET
    @Path("/eu")
    @Operation(summary = "Usuário da sessão atual (valida o token)")
    public UsuarioLogadoResponse eu(@HeaderParam("Authorization") String authorization) {
        return service.usuarioAtual(authorization);
    }
}
