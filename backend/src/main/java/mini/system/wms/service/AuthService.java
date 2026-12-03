package mini.system.wms.service;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Objects;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.LockModeType;
import jakarta.transaction.Transactional;

import mini.system.wms.api.dto.auth.LoginRequest;
import mini.system.wms.api.dto.auth.LoginResponse;
import mini.system.wms.api.dto.auth.UsuarioLogadoResponse;
import mini.system.wms.entity.Armazem;
import mini.system.wms.entity.Usuario;
import mini.system.wms.entity.enums.PerfilUsuario;
import mini.system.wms.entity.enums.StatusArmazem;
import mini.system.wms.exception.AutenticacaoException;
import mini.system.wms.exception.AcessoNegadoException;
import mini.system.wms.exception.BusinessException;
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
    @jakarta.inject.Inject mini.system.wms.security.LimiteAutenticacao limiteAutenticacao;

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
        return login(request, admin, null);
    }

    @Transactional
    public LoginResponse login(LoginRequest request, boolean admin, String slug) {
        String login = normalizarLogin(request.login());
        limiteAutenticacao.verificarLogin(login);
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
        if (admin != ehMaster || (slug != null && (usuario.armazem == null || !slug.equals(usuario.armazem.slug)))) {
            throw new AutenticacaoException(MSG_CREDENCIAIS);
        }
        validarSituacao(usuario);

        if (ehMaster) {
            var desafio = jwtService.emitirDesafioMfa(usuario);
            return new LoginResponse(desafio.token(), desafio.expiraEm().toString(), UsuarioLogadoResponse.from(usuario), true);
        }

        usuario.ultimoLoginEm = LocalDateTime.now();
        return emitirSessao(usuario);
    }

    private LoginResponse emitirSessao(Usuario usuario) {
        JwtService.TokenEmitido emitido = jwtService.emitir(usuario);
        return new LoginResponse(
                emitido.token(), emitido.expiraEm().toString(), UsuarioLogadoResponse.from(usuario));
    }

    public String autorizarReabertura(LoginRequest request, Usuario operador) {
        var negada = new AcessoNegadoException(
                "Informe as credenciais de um supervisor ativo desta unidade, com senha definitiva.");
        if (request.senha().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw negada;
        }
        String login = normalizarLogin(request.login());
        limiteAutenticacao.verificarReabertura(login, operador.id);
        Usuario supervisor = usuarioRepository.findByLogin(login).orElse(null);
        if (supervisor == null) {
            senhaService.gastarTempo(request.senha());
            throw negada;
        }
        if (!senhaService.confere(request.senha(), supervisor.senhaHash)
                || supervisor.perfil != PerfilUsuario.SUPERVISOR || !supervisor.ativo
                || supervisor.motivoSuspensao != null || supervisor.trocaSenhaObrigatoria
                || supervisor.armazem == null || !Objects.equals(supervisor.armazem.id, operador.armazem.id)
                || supervisor.armazem.status != StatusArmazem.ATIVO) {
            throw negada;
        }
        return "Operador: " + operador.login + " | Supervisor: " + supervisor.login;
    }

    /**
     * Valida o cabeçalho Authorization (Bearer), recarrega o usuário e confere que
     * ele e o armazém continuam ativos. Usado pelo filtro de segurança e por /auth/eu.
     */
    @Transactional
    public Usuario autenticar(String authorization) {
        DadosToken dados = extrairToken(authorization);
        if (dados.perfil() == PerfilUsuario.MASTER && !"verificado".equals(dados.etapaMfa())) {
            throw new AutenticacaoException("Conclua a autenticação em dois fatores da conta MASTER.");
        }
        Usuario usuario = usuarioRepository.findById(dados.usuarioId());
        validarSessao(usuario, dados);
        return usuario;
    }

    Usuario bloquearMasterDoDesafio(String authorization) {
        DadosToken dados = extrairToken(authorization);
        if (dados.perfil() != PerfilUsuario.MASTER || !"desafio".equals(dados.etapaMfa())) {
            throw new AutenticacaoException("Inicie um novo acesso ao painel para confirmar o segundo fator.");
        }
        Usuario usuario = usuarioRepository.findById(dados.usuarioId(), LockModeType.PESSIMISTIC_WRITE);
        validarSessao(usuario, dados);
        return usuario;
    }

    @Transactional
    public LoginResponse alterarSenhaObrigatoria(String authorization, String novaSenha) {
        DadosToken dados = extrairToken(authorization);
        if (dados.perfil() == PerfilUsuario.MASTER) {
            throw new AutenticacaoException("Esta troca de senha é exclusiva das contas de unidade.");
        }
        Usuario usuario = usuarioRepository.findById(dados.usuarioId(), LockModeType.PESSIMISTIC_WRITE);
        validarSessao(usuario, dados);
        if (!usuario.trocaSenhaObrigatoria) {
            throw new BusinessException("Esta conta não tem uma troca de senha pendente.");
        }
        if (novaSenha.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BusinessException("A nova senha pode ter no máximo 72 bytes em UTF-8.");
        }
        if (senhaService.confere(novaSenha, usuario.senhaHash)) {
            throw new BusinessException("Escolha uma senha diferente da senha temporária.");
        }
        usuario.senhaHash = senhaService.gerarHash(novaSenha);
        usuario.versaoCredencial++;
        usuario.trocaSenhaObrigatoria = false;
        return emitirSessao(usuario);
    }

    private DadosToken extrairToken(String authorization) {
        if (authorization == null || !authorization.regionMatches(true, 0, "Bearer ", 0, 7)) {
            throw new AutenticacaoException("Faça login para continuar.");
        }
        String token = authorization.substring(7).trim();
        if (token.isEmpty()) {
            throw new AutenticacaoException("Faça login para continuar.");
        }
        return jwtService.verificar(token);
    }

    private void validarSessao(Usuario usuario, DadosToken dados) {
        if (usuario == null || usuario.perfil != dados.perfil()
                || usuario.versaoCredencial != dados.versaoCredencial()
                || !Objects.equals(usuario.armazem != null ? usuario.armazem.id : null, dados.armazemId())) {
            throw new AutenticacaoException("Sessão inválida. Faça login novamente.");
        }
        validarSituacao(usuario);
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
        if (usuario.motivoSuspensao != null) {
            throw new AutenticacaoException("Seu acesso foi suspenso. Motivo: " + usuario.motivoSuspensao);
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
