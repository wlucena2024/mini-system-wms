package mini.system.wms.security;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.HttpMethod;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.HttpHeaders;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.resteasy.reactive.server.ServerRequestFilter;

import mini.system.wms.entity.Usuario;
import mini.system.wms.entity.enums.PerfilUsuario;
import mini.system.wms.exception.AcessoNegadoException;
import mini.system.wms.integracao.IntegracaoCredenciais;
import mini.system.wms.integracao.IntegracaoRequisicao;
import mini.system.wms.service.AuthService;
import mini.system.wms.service.VerificacaoBanco;

/**
 * Exige token JWT em todos os endpoints /api (exceto os de login) e separa as
 * áreas: /api/admin/** só para o MASTER; os demais endpoints operacionais só
 * para usuários de armazém/loja. A situação do usuário e do armazém é conferida
 * a cada requisição, então suspender um armazém bloqueia o acesso na hora.
 */
@ApplicationScoped
public class AuthFilter {

    private final AuthService authService;
    private final ArmazemAutenticado armazemAutenticado;
    private final AdministradorAutenticado administrador;
    private final IntegracaoCredenciais credenciais;
    private final IntegracaoRequisicao integracao;
    private final boolean habilitado;
    @jakarta.inject.Inject VerificacaoBanco banco;
    @jakarta.inject.Inject RotaUnidade rotaUnidade;

    public AuthFilter(
            AuthService authService,
            ArmazemAutenticado armazemAutenticado,
            AdministradorAutenticado administrador,
            IntegracaoCredenciais credenciais,
            IntegracaoRequisicao integracao,
            @ConfigProperty(name = "wms.security.enabled", defaultValue = "true") boolean habilitado) {
        this.authService = authService;
        this.armazemAutenticado = armazemAutenticado;
        this.administrador = administrador;
        this.credenciais = credenciais;
        this.integracao = integracao;
        this.habilitado = habilitado;
    }

    @ServerRequestFilter(priority = Priorities.AUTHENTICATION)
    public void autenticar(ContainerRequestContext contexto) {
        if (HttpMethod.OPTIONS.equals(contexto.getMethod())) {
            return;
        }
        String caminho = contexto.getUriInfo().getPath();
        if (!caminho.startsWith("/")) {
            caminho = "/" + caminho;
        }
        if (!caminho.startsWith("/api/")) return;
        if (rotaUnidade.slug() != null && (caminho.equals("/api/admin") || caminho.startsWith("/api/admin/")
                || caminho.equals("/api/auth/admin") || caminho.startsWith("/api/auth/admin/"))) {
            throw new mini.system.wms.exception.EntityNotFoundException("Rota indisponível para a unidade.");
        }
        if (habilitado && !banco.prontaParaRequisicao()) {
            var status = jakarta.ws.rs.core.Response.Status.SERVICE_UNAVAILABLE;
            contexto.abortWith(jakarta.ws.rs.core.Response.status(status)
                    .type(jakarta.ws.rs.core.MediaType.APPLICATION_JSON)
                    .entity(mini.system.wms.exception.ErrorResponse.of(status,
                            "Banco indisponível ou com migrações pendentes.", rotaUnidade.caminho(caminho))).build());
            return;
        }
        if (ehLogin(caminho)) return;
        if ("/api/webhooks/asaas".equals(caminho) && HttpMethod.POST.equals(contexto.getMethod())
                && rotaUnidade.slug() == null) return;
        // O PortalClienteResource valida o link revogável e configura o RLS antes de consultar qualquer pedido.
        if (caminho.equals("/api/portal-cliente") || caminho.startsWith("/api/portal-cliente/")) return;
        if (caminho.equals("/api/integracao/v1/swagger.json")
                && (HttpMethod.GET.equals(contexto.getMethod()) || HttpMethod.HEAD.equals(contexto.getMethod()))) {
            return;
        }

        if (caminho.equals("/api/integracao/v1") || caminho.startsWith("/api/integracao/v1/")) {
            var acesso = credenciais.autenticar(contexto.getHeaderString(HttpHeaders.AUTHORIZATION));
            rotaUnidade.exigirAcesso(acesso.unidade());
            integracao.iniciar(acesso);
            Usuario tecnico = new Usuario();
            tecnico.armazem = acesso.unidade();
            tecnico.perfil = PerfilUsuario.OPERADOR;
            tecnico.login = acesso.ator();
            armazemAutenticado.definir(tecnico);
            return;
        }
        if (!habilitado && rotaUnidade.slug() == null) return;
        Usuario usuario = authService.autenticar(contexto.getHeaderString(HttpHeaders.AUTHORIZATION));
        rotaUnidade.exigirAcesso(usuario.armazem);

        if (usuario.trocaSenhaObrigatoria
                && !caminho.equals("/api/auth/alterar-senha") && !caminho.equals("/api/auth/eu")) {
            throw new AcessoNegadoException("Defina uma nova senha para continuar.");
        }

        boolean areaAdmin = caminho.startsWith("/api/admin/");
        boolean areaAuth = caminho.startsWith("/api/auth/");
        if (usuario.perfil == PerfilUsuario.MASTER) {
            if (!areaAdmin && !areaAuth) {
                throw new AcessoNegadoException(
                        "O administrador geral não opera dados de armazéns. Use o painel administrativo.");
            }
            if (areaAdmin) {
                administrador.definir(usuario);
            }
        } else if (areaAdmin) {
            throw new AcessoNegadoException("Acesso restrito ao administrador geral.");
        } else if (!areaAuth) {
            AcessoTelas.exigir(usuario, caminho, contexto.getMethod());
            armazemAutenticado.definir(usuario);
        }
    }

    private static boolean ehLogin(String caminho) {
        return caminho.equals("/api/auth/login") || caminho.equals("/api/auth/admin/login")
                || caminho.equals("/api/auth/admin/mfa/preparar") || caminho.equals("/api/auth/admin/mfa/verificar");
    }
}
