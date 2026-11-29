package mini.system.wms.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.LockModeType;
import jakarta.transaction.Transactional;

import mini.system.wms.api.dto.armazem.ArmazemRequest;
import mini.system.wms.api.dto.armazem.ArmazemResponse;
import mini.system.wms.api.dto.armazem.SenhaTemporariaResponse;
import mini.system.wms.entity.Armazem;
import mini.system.wms.entity.Usuario;
import mini.system.wms.entity.enums.PerfilUsuario;
import mini.system.wms.entity.enums.StatusArmazem;
import mini.system.wms.entity.enums.TipoDocumento;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.repository.ArmazemRepository;
import mini.system.wms.repository.UsuarioRepository;
import mini.system.wms.security.SenhaService;
import mini.system.wms.util.Documentos;

/**
 * Cadastro e ciclo de vida de armazéns/lojas (área do administrador geral):
 * criar (com o supervisor), editar, suspender, inativar, reativar e excluir.
 */
@ApplicationScoped
public class ArmazemService {

    private final ArmazemRepository armazemRepository;
    private final UsuarioRepository usuarioRepository;
    private final SenhaService senhaService;

    public ArmazemService(ArmazemRepository armazemRepository, UsuarioRepository usuarioRepository,
            SenhaService senhaService) {
        this.armazemRepository = armazemRepository;
        this.usuarioRepository = usuarioRepository;
        this.senhaService = senhaService;
    }

    public List<ArmazemResponse> listar(StatusArmazem status) {
        return armazemRepository.listarOrdenado(status).stream().map(this::paraResposta).toList();
    }

    public ArmazemResponse buscar(Long id) {
        return paraResposta(obter(id));
    }

    @Transactional
    public ArmazemResponse criar(ArmazemRequest request) {
        if (request.supervisor() == null) {
            throw new BusinessException("Informe o usuário supervisor do armazém.");
        }
        String loginSupervisor = AuthService.normalizarLogin(request.supervisor().login());
        validarLogin(loginSupervisor);
        if (usuarioRepository.findByLogin(loginSupervisor).isPresent()) {
            throw new ConflictException("Já existe um usuário com o login " + loginSupervisor + ".");
        }

        Armazem armazem = new Armazem();
        aplicar(armazem, request);
        armazem.status = StatusArmazem.ATIVO;
        armazem.criadoEm = LocalDateTime.now();
        armazemRepository.persist(armazem);

        Usuario supervisor = new Usuario();
        supervisor.armazem = armazem;
        supervisor.nome = request.supervisor().nome().trim();
        supervisor.login = loginSupervisor;
        supervisor.senhaHash = senhaService.gerarHash(request.supervisor().senha());
        supervisor.perfil = PerfilUsuario.SUPERVISOR;
        supervisor.ativo = true;
        supervisor.criadoEm = LocalDateTime.now();
        usuarioRepository.persist(supervisor);

        return paraResposta(armazem);
    }

    @Transactional
    public ArmazemResponse atualizar(Long id, ArmazemRequest request) {
        Armazem armazem = obter(id);
        aplicar(armazem, request);
        armazem.atualizadoEm = LocalDateTime.now();
        return paraResposta(armazem);
    }

    /** Bloqueio temporário (ex.: falta de pagamento da licença). */
    @Transactional
    public ArmazemResponse suspender(Long id, String motivo) {
        return mudarStatus(id, StatusArmazem.SUSPENSO, motivo);
    }

    @Transactional
    public ArmazemResponse inativar(Long id, String motivo) {
        return mudarStatus(id, StatusArmazem.INATIVO, motivo);
    }

    @Transactional
    public ArmazemResponse reativar(Long id) {
        return mudarStatus(id, StatusArmazem.ATIVO, null);
    }

    @Transactional
    public SenhaTemporariaResponse redefinirSenhaSupervisor(Long id) {
        obter(id);
        Usuario supervisor = usuarioRepository.findSupervisor(id, LockModeType.PESSIMISTIC_WRITE)
                .orElseThrow(() -> new EntityNotFoundException("A unidade não tem um supervisor cadastrado."));
        String senhaTemporaria = senhaService.gerarTemporaria();
        supervisor.senhaHash = senhaService.gerarHash(senhaTemporaria);
        supervisor.versaoCredencial++;
        supervisor.trocaSenhaObrigatoria = true;
        return new SenhaTemporariaResponse(supervisor.login, senhaTemporaria);
    }

    /**
     * Exclui o armazém e os usuários dele. Quando os dados operacionais passarem a
     * ser isolados por armazém (etapa seguinte), a exclusão será bloqueada se
     * houver movimentação, sugerindo inativar.
     */
    @Transactional
    public void excluir(Long id) {
        Armazem armazem = obter(id);
        usuarioRepository.excluirPorArmazem(armazem.id);
        armazemRepository.delete(armazem);
    }

    // ---------------------------------------------------------------- internos

    private ArmazemResponse mudarStatus(Long id, StatusArmazem novo, String motivo) {
        Armazem armazem = obter(id);
        armazem.status = novo;
        armazem.motivoStatus = novo == StatusArmazem.ATIVO ? null : limpar(motivo);
        armazem.atualizadoEm = LocalDateTime.now();
        return paraResposta(armazem);
    }

    private Armazem obter(Long id) {
        Armazem armazem = armazemRepository.findById(id);
        if (armazem == null) {
            throw new EntityNotFoundException("Armazém não encontrado: " + id);
        }
        return armazem;
    }

    /** Copia e normaliza os dados do request, validando CPF/CNPJ e unicidade. */
    private void aplicar(Armazem armazem, ArmazemRequest request) {
        String documento = Documentos.apenasDigitos(request.documento());
        if (request.tipoDocumento() == TipoDocumento.CPF) {
            if (!Documentos.cpfValido(documento)) {
                throw new BusinessException("CPF inválido.");
            }
        } else if (!Documentos.cnpjValido(documento)) {
            throw new BusinessException("CNPJ inválido.");
        }
        armazemRepository.findByDocumento(documento).ifPresent(existente -> {
            if (!existente.id.equals(armazem.id)) {
                throw new ConflictException("Já existe um armazém/loja cadastrado com este documento.");
            }
        });
        String cep = Documentos.apenasDigitos(request.cep());
        if (cep.length() != 8) {
            throw new BusinessException("CEP inválido.");
        }

        armazem.tipo = request.tipo();
        armazem.tipoDocumento = request.tipoDocumento();
        armazem.documento = documento;
        armazem.nome = request.nome().trim();
        armazem.cep = cep;
        armazem.logradouro = request.logradouro().trim();
        armazem.numero = request.numero().trim();
        armazem.complemento = limpar(request.complemento());
        armazem.bairro = request.bairro().trim();
        armazem.cidade = request.cidade().trim();
        armazem.uf = request.uf().trim().toUpperCase(Locale.ROOT);

        // Dados fiscais só existem para CNPJ e são sempre opcionais.
        boolean pj = request.tipoDocumento() == TipoDocumento.CNPJ;
        armazem.nomeFantasia = pj ? limpar(request.nomeFantasia()) : null;
        armazem.inscricaoEstadual = pj ? limpar(request.inscricaoEstadual()) : null;
        armazem.inscricaoMunicipal = pj ? limpar(request.inscricaoMunicipal()) : null;
        armazem.regimeTributario = pj ? limpar(request.regimeTributario()) : null;
        armazem.cnae = pj ? limpar(request.cnae()) : null;
    }

    private void validarLogin(String login) {
        if (!login.matches("^[a-z0-9._@-]{3,60}$")) {
            throw new BusinessException(
                    "Login inválido: use de 3 a 60 caracteres entre letras, números, ponto, hífen, sublinhado ou @.");
        }
    }

    private ArmazemResponse paraResposta(Armazem armazem) {
        Usuario supervisor = usuarioRepository.findSupervisor(armazem.id).orElse(null);
        return ArmazemResponse.from(
                armazem,
                supervisor != null ? supervisor.nome : null,
                supervisor != null ? supervisor.login : null,
                usuarioRepository.contarPorArmazem(armazem.id));
    }

    private static String limpar(String valor) {
        if (valor == null) {
            return null;
        }
        String texto = valor.trim();
        return texto.isEmpty() ? null : texto;
    }
}
