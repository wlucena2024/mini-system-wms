package mini.system.wms.service;

import java.time.LocalDateTime;
import java.util.Locale;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import mini.system.wms.api.dto.auth.LoginRequest;
import mini.system.wms.api.dto.auth.LoginResponse;
import mini.system.wms.api.dto.auth.UsuarioLogadoResponse;
import mini.system.wms.entity.Armazem;
import mini.system.wms.entity.Usuario;
import mini.system.wms.entity.enums.PerfilUsuario;
import mini.system.wms.entity.enums.StatusArmazem;
import mini.system.wms.exception.AutenticacaoException;
import mini.system.wms.repository.UsuarioRepository;
import mini.system.wms.security.DadosToken;
import mini.system.wms.security.JwtService;
import mini.system.wms.security.SenhaService;

/**
 * Login e validação de sessão. Há dois logins separados: o de armazém/loja
 * (SUPERVISOR e OPERADOR) e o do administrador geral (MASTER). Um não aceita
 * as credenciais do outro.
 */
@ApplicationScoped
public class AuthService {

    private static final String MSG_CREDENCIAIS = "Login ou senha inválidos.";

    private final UsuarioRepository usuarioRepository;
    private final SenhaService senhaService;
    private final JwtService jwtService;

    public AuthService(UsuarioRepository usuarioRepository, SenhaService senhaService,
            JwtService jwtService) {
        this.usuarioRepository = usuarioRepository;
        this.senhaService = senhaService;
        this.jwtService = jwtService;
    }

    /**
     * @param admin true = login do administrador geral; false = login de armazém/loja
     */
    @Transactional
    public LoginResponse login(LoginRequest request, boolean admin) {
        String login = normalizarLogin(request.login());
        Usuario usuario = usuarioRepository.findByLogin(login).orElse(null);

        if (usuario == null) {
            senhaService.gastarTempo(request.senha());
            throw new AutenticacaoException(MSG_CREDENCIAIS);
        }
        if (!senhaService.confere(request.senha(), usuario.senhaHash)) {
            throw new AutenticacaoException(MSG_CREDENCIAIS);
        }
        // Mesma mensagem genérica: não revela que o login existe em outra área.
        boolean ehMaster = usuario.perfil == PerfilUsuario.MASTER;
        if (admin != ehMaster) {
            throw new AutenticacaoException(MSG_CREDENCIAIS);
        }
        validarSituacao(usuario);

        usuario.ultimoLoginEm = LocalDateTime.now();
        JwtService.TokenEmitido emitido = jwtService.emitir(usuario);
        return new LoginResponse(
                emitido.token(), emitido.expiraEm().toString(), UsuarioLogadoResponse.from(usuario));
    }

    /**
     * Valida o cabeçalho Authorization (Bearer), recarrega o usuário e confere que
     * ele e o armazém continuam ativos. Usado pelo filtro de segurança e por /auth/eu.
     */
    @Transactional
    public Usuario autenticar(String authorization) {
        if (authorization == null || !authorization.regionMatches(true, 0, "Bearer ", 0, 7)) {
            throw new AutenticacaoException("Faça login para continuar.");
        }
        String token = authorization.substring(7).trim();
        if (token.isEmpty()) {
            throw new AutenticacaoException("Faça login para continuar.");
        }
        DadosToken dados = jwtService.verificar(token);
        Usuario usuario = usuarioRepository.findById(dados.usuarioId());
        if (usuario == null || usuario.perfil != dados.perfil()) {
            throw new AutenticacaoException("Sessão inválida. Faça login novamente.");
        }
        validarSituacao(usuario);
        return usuario;
    }

    @Transactional
    public UsuarioLogadoResponse usuarioAtual(String authorization) {
        return UsuarioLogadoResponse.from(autenticar(authorization));
    }

    /** Bloqueia usuário inativo e armazém suspenso/inativo (ex.: falta de pagamento). */
    private void validarSituacao(Usuario usuario) {
        if (!usuario.ativo) {
            throw new AutenticacaoException("Usuário inativo. Procure o supervisor do seu armazém.");
        }
        if (usuario.perfil == PerfilUsuario.MASTER) {
            return;
        }
        Armazem armazem = usuario.armazem;
        if (armazem == null) {
            throw new AutenticacaoException("Usuário sem armazém vinculado.");
        }
        if (armazem.status == StatusArmazem.SUSPENSO) {
            String motivo = armazem.motivoStatus != null && !armazem.motivoStatus.isBlank()
                    ? " Motivo: " + armazem.motivoStatus + "."
                    : "";
            throw new AutenticacaoException(
                    "O acesso deste armazém está suspenso." + motivo + " Entre em contato com o administrador.");
        }
        if (armazem.status == StatusArmazem.INATIVO) {
            throw new AutenticacaoException(
                    "Este armazém está inativo. Entre em contato com o administrador.");
        }
    }

    static String normalizarLogin(String login) {
        return login == null ? "" : login.trim().toLowerCase(Locale.ROOT);
    }
}
