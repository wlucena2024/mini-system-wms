package mini.system.wms.service;

import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.LockModeType;
import jakarta.transaction.Transactional;

import mini.system.wms.api.dto.armazem.ArmazemRequest;
import mini.system.wms.api.dto.armazem.ArmazemResponse;
import mini.system.wms.api.dto.armazem.OperadorRequest;
import mini.system.wms.api.dto.armazem.MeuAcessoRequest;
import mini.system.wms.api.dto.armazem.SenhaTemporariaResponse;
import mini.system.wms.api.dto.armazem.UsuarioUnidadeResponse;
import mini.system.wms.entity.Armazem;
import mini.system.wms.entity.Usuario;
import mini.system.wms.entity.enums.PerfilUsuario;
import mini.system.wms.entity.enums.PermissaoTela;
import mini.system.wms.entity.enums.StatusArmazem;
import mini.system.wms.entity.enums.TipoDocumento;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.AcessoNegadoException;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.repository.ArmazemRepository;
import mini.system.wms.repository.UsuarioRepository;
import mini.system.wms.security.AdministradorAutenticado;
import mini.system.wms.security.ArmazemAutenticado;
import mini.system.wms.security.SenhaService;
import mini.system.wms.service.AuditoriaAdminService.Acao;
import mini.system.wms.util.Documentos;
import mini.system.wms.security.RotaUnidade;

/**
 * Cadastro e ciclo de vida de armazéns/lojas (área do administrador geral):
 * criar (com o supervisor), editar, suspender, inativar, reativar e excluir.
 */
@ApplicationScoped
public class ArmazemService {

    private final ArmazemRepository armazemRepository;
    private final UsuarioRepository usuarioRepository;
    private final SenhaService senhaService;
    private final AuditoriaAdminService auditoria;
    private final AdministradorAutenticado administrador;
    private final ArmazemAutenticado armazemAutenticado;
    private final LicencasRegistro licencas;

    public ArmazemService(ArmazemRepository armazemRepository, UsuarioRepository usuarioRepository,
            SenhaService senhaService, AuditoriaAdminService auditoria, AdministradorAutenticado administrador,
            ArmazemAutenticado armazemAutenticado, LicencasRegistro licencas) {
        this.armazemRepository = armazemRepository;
        this.usuarioRepository = usuarioRepository;
        this.senhaService = senhaService;
        this.auditoria = auditoria;
        this.administrador = administrador;
        this.armazemAutenticado = armazemAutenticado;
        this.licencas = licencas;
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
        armazem.slug = gerarSlug(armazem, request.slug());
        armazem.status = StatusArmazem.ATIVO;
        armazem.criadoEm = LocalDateTime.now();
        armazemRepository.persist(armazem);

        Usuario supervisor = novoSupervisor(armazem, request.supervisor().nome().trim(), loginSupervisor);
        supervisor.senhaHash = senhaService.gerarHash(request.supervisor().senha());
        usuarioRepository.persist(supervisor);

        return paraResposta(armazem);
    }

    public record UnidadeDemo(ArmazemResponse unidade, SenhaTemporariaResponse acesso) {}

    @Transactional
    public UnidadeDemo criarDemonstracao() {
        administrador.exigir();
        String sufixo = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        Armazem unidade = new Armazem();
        unidade.slug = "demonstracao-" + sufixo;
        unidade.demonstracao = true;
        unidade.tipo = mini.system.wms.entity.enums.TipoArmazem.ARMAZEM;
        unidade.tipoDocumento = TipoDocumento.CNPJ;
        unidade.documento = "DEMO" + sufixo.toUpperCase(Locale.ROOT);
        unidade.nome = "Demonstração PonteWMS";
        unidade.cep = "00000000";
        unidade.logradouro = "Rua de Demonstração";
        unidade.numero = "1";
        unidade.bairro = "Ambiente fictício";
        unidade.cidade = "Cidade de Demonstração";
        unidade.uf = "SP";
        unidade.criadoEm = LocalDateTime.now();
        armazemRepository.persist(unidade);
        Usuario supervisor = novoSupervisor(unidade, "Supervisor de demonstração", "supervisor-demo-" + sufixo);
        SenhaTemporariaResponse acesso = gerarSenhaTemporaria(supervisor);
        usuarioRepository.persist(supervisor);
        return new UnidadeDemo(paraResposta(unidade), acesso);
    }

    @Transactional
    public ArmazemResponse atualizar(Long id, ArmazemRequest request) {
        Armazem armazem = obter(id);
        if (armazem.demonstracao) throw new ConflictException("A unidade de demonstração usa cadastro fictício próprio.");
        if (request.slug() != null && !armazem.slug.equals(RotaUnidade.normalizar(request.slug()))) {
            throw new ConflictException("O slug da unidade é permanente para preservar os links de acesso.");
        }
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
        Armazem unidade = obter(id);
        Usuario supervisor = usuarioRepository.findSupervisor(id, LockModeType.PESSIMISTIC_WRITE)
                .orElseThrow(() -> new EntityNotFoundException("A unidade não tem um supervisor cadastrado."));
        var temporaria = gerarSenhaTemporaria(supervisor);
        auditoria.registrar(Acao.SENHA_SUPERVISOR_REDEFINIDA, id, unidade.nome, supervisor.login);
        return temporaria;
    }

    @Transactional
    public List<UsuarioUnidadeResponse> listarUsuarios(Long unidadeId) {
        var gestao = autorizarGestao(unidadeId, LockModeType.NONE);
        return usuarioRepository.list("armazem.id = ?1 order by nome, id", gestao.unidade.id).stream()
                .map(UsuarioUnidadeResponse::from).toList();
    }

    @Transactional
    public SenhaTemporariaResponse criarOperador(Long unidadeId, OperadorRequest request) {
        var gestao = autorizarGestao(unidadeId, LockModeType.PESSIMISTIC_WRITE);
        licencas.exigirVaga(gestao.unidade.id);
        Usuario operador = new Usuario();
        operador.armazem = gestao.unidade;
        operador.perfil = PerfilUsuario.OPERADOR;
        operador.permissoesTelas = 0L;
        operador.criadoEm = LocalDateTime.now();
        aplicarCadastroOperador(gestao, operador, request);
        var temporaria = gerarSenhaTemporaria(operador);
        usuarioRepository.persist(operador);
        registrar(gestao, Acao.OPERADOR_CRIADO, operador);
        return temporaria;
    }

    public record AtualizacaoMeuAcesso(boolean reautenticar) {}

    @Transactional
    public AtualizacaoMeuAcesso editarMeuAcesso(MeuAcessoRequest request) {
        var gestao = autorizarGestao(null, LockModeType.PESSIMISTIC_WRITE);
        var titular = gestao.ator();
        if (titular.perfil != PerfilUsuario.SUPERVISOR) {
            throw new AcessoNegadoException("A configuração do próprio acesso é reservada ao supervisor titular.");
        }
        boolean mudouFuncao = titular.funcaoSeparador != request.funcaoSeparador()
                || titular.funcaoConferente != request.funcaoConferente();
        titular.funcaoSeparador = request.funcaoSeparador();
        titular.funcaoConferente = request.funcaoConferente();
        boolean mudouAcesso = aplicarPermissoes(titular, request.permissoesTelas());
        if (mudouAcesso) {
            titular.versaoCredencial++;
            registrar(gestao, Acao.PERMISSOES_TELAS_ALTERADAS, titular);
        }
        if (mudouFuncao) registrar(gestao, Acao.FUNCOES_OPERACIONAIS_ALTERADAS, titular);
        return new AtualizacaoMeuAcesso(mudouAcesso);
    }

    @Transactional
    public UsuarioUnidadeResponse editarOperador(Long unidadeId, Long usuarioId, OperadorRequest request) {
        var gestao = autorizarGestao(unidadeId, LockModeType.PESSIMISTIC_WRITE);
        Usuario operador = obterOperador(gestao, usuarioId);
        boolean delegacaoAnterior = operador.gerenciaUsuarios;
        long permissoesAnteriores = PermissaoTela.efetivas(operador);
        String loginAnterior = operador.login;
        aplicarCadastroOperador(gestao, operador, request);
        boolean delegacaoAlterada = operador.gerenciaUsuarios != delegacaoAnterior;
        boolean permissoesAlteradas = permissoesAnteriores != PermissaoTela.efetivas(operador);
        if (delegacaoAlterada || permissoesAlteradas || !loginAnterior.equals(operador.login)) operador.versaoCredencial++;
        registrar(gestao, Acao.OPERADOR_EDITADO, operador);
        if (delegacaoAlterada) registrar(gestao, Acao.DELEGACAO_ALTERADA, operador);
        if (permissoesAlteradas) registrar(gestao, Acao.PERMISSOES_TELAS_ALTERADAS, operador);
        return UsuarioUnidadeResponse.from(operador);
    }

    @Transactional
    public UsuarioUnidadeResponse alterarAcessoOperador(Long unidadeId, Long usuarioId, boolean ativo) {
        return alterarSituacaoOperador(unidadeId, usuarioId, ativo ? StatusArmazem.ATIVO : StatusArmazem.INATIVO, null);
    }

    @Transactional
    public UsuarioUnidadeResponse alterarSituacaoOperador(Long unidadeId, Long usuarioId, StatusArmazem status, String motivo) {
        var gestao = autorizarGestao(unidadeId, LockModeType.PESSIMISTIC_WRITE);
        Usuario operador = obterOperador(gestao, usuarioId);
        boolean ativo = status != StatusArmazem.INATIVO;
        String advertencia = status == StatusArmazem.SUSPENSO ? limpar(motivo) : null;
        if (status == StatusArmazem.SUSPENSO && advertencia == null) {
            throw new BusinessException("Informe a advertência que será exibida ao usuário no login.");
        }
        if (ativo && !operador.ativo) licencas.exigirVaga(gestao.unidade.id);
        if (operador.ativo != ativo || !Objects.equals(operador.motivoSuspensao, advertencia)) {
            operador.ativo = ativo;
            operador.motivoSuspensao = advertencia;
            operador.versaoCredencial++;
            registrar(gestao, switch (status) {
                case ATIVO -> Acao.OPERADOR_ATIVADO;
                case INATIVO -> Acao.OPERADOR_BLOQUEADO;
                case SUSPENSO -> Acao.OPERADOR_SUSPENSO;
            }, operador);
        }
        return UsuarioUnidadeResponse.from(operador);
    }

    @Transactional
    public SenhaTemporariaResponse redefinirSenhaOperador(Long unidadeId, Long usuarioId) {
        var gestao = autorizarGestao(unidadeId, LockModeType.PESSIMISTIC_WRITE);
        Usuario operador = obterOperador(gestao, usuarioId);
        var temporaria = gerarSenhaTemporaria(operador);
        registrar(gestao, Acao.SENHA_OPERADOR_REDEFINIDA, operador);
        return temporaria;
    }

    private record Gestao(Usuario ator, Armazem unidade) {
        boolean podeDelegar() { return ator.perfil != PerfilUsuario.OPERADOR; }
    }

    private Gestao autorizarGestao(Long unidadeId, LockModeType lock) {
        if (unidadeId != null) {
            return new Gestao(administrador.exigir(), obter(unidadeId));
        }
        var autenticado = armazemAutenticado.exigirUsuario();
        var ator = usuarioRepository.findById(autenticado.id, lock);
        if (ator == null || !ator.ativo || ator.motivoSuspensao != null || ator.trocaSenhaObrigatoria
                || ator.versaoCredencial != autenticado.versaoCredencial || ator.armazem == null
                || ator.armazem.status != StatusArmazem.ATIVO
                || (ator.perfil != PerfilUsuario.SUPERVISOR && !ator.gerenciaUsuarios)) {
            throw new AcessoNegadoException("A gestão de usuários exige autorização de supervisor nesta unidade.");
        }
        return new Gestao(ator, ator.armazem);
    }

    private Usuario obterOperador(Gestao gestao, Long usuarioId) {
        var operador = usuarioRepository.find("id = ?1 and armazem.id = ?2 and perfil = ?3",
                    usuarioId, gestao.unidade.id, PerfilUsuario.OPERADOR)
                .withLock(LockModeType.PESSIMISTIC_WRITE).firstResultOptional()
                .orElseThrow(() -> new EntityNotFoundException("Operador não encontrado nesta unidade."));
        if (operador.id.equals(gestao.ator.id) || (operador.gerenciaUsuarios && !gestao.podeDelegar())) {
            throw new AcessoNegadoException("A alteração deste usuário é restrita ao supervisor titular.");
        }
        if (!gestao.podeDelegar() && (PermissaoTela.efetivas(operador) & ~PermissaoTela.efetivas(gestao.ator)) != 0) {
            throw new AcessoNegadoException("Este operador possui telas restritas à gestão do supervisor titular.");
        }
        return operador;
    }

    private void aplicarCadastroOperador(Gestao gestao, Usuario operador, OperadorRequest request) {
        if (request.funcaoSeparador() != null) operador.funcaoSeparador = request.funcaoSeparador();
        if (request.funcaoConferente() != null) operador.funcaoConferente = request.funcaoConferente();
        String login = AuthService.normalizarLogin(request.login());
        validarLogin(login);
        usuarioRepository.findByLogin(login).filter(outro -> !outro.id.equals(operador.id)).ifPresent(outro -> {
            throw new ConflictException("Já existe um usuário com este login.");
        });
        if (request.gerenciaUsuarios() != null && operador.gerenciaUsuarios != request.gerenciaUsuarios()) {
            if (!gestao.podeDelegar()) {
                throw new AcessoNegadoException("Somente o supervisor titular pode delegar a gestão de usuários.");
            }
            operador.gerenciaUsuarios = request.gerenciaUsuarios();
        }
        if (request.permissoesTelas() != null) {
            if (!gestao.podeDelegar() && PermissaoTela.mascara(request.permissoesTelas()) != PermissaoTela.efetivas(operador)) {
                throw new AcessoNegadoException("A configuração das telas é restrita ao supervisor titular.");
            }
            if (gestao.podeDelegar()) aplicarPermissoes(operador, request.permissoesTelas());
        }
        operador.nome = request.nome().trim();
        operador.login = login;
    }

    private static boolean aplicarPermissoes(Usuario usuario, Set<PermissaoTela> solicitadas) {
        var telas = EnumSet.noneOf(PermissaoTela.class);
        telas.addAll(solicitadas);
        if (telas.contains(PermissaoTela.ESTRATEGIAS_EDITAR)) telas.add(PermissaoTela.ESTRATEGIAS);
        long antes = PermissaoTela.efetivas(usuario);
        usuario.permissoesTelas = usuario.perfil == PerfilUsuario.SUPERVISOR && telas.size() == PermissaoTela.values().length
                ? null : PermissaoTela.mascara(telas);
        return antes != PermissaoTela.efetivas(usuario);
    }

    private void registrar(Gestao gestao, Acao acao, Usuario operador) {
        auditoria.registrar(gestao.ator, acao, gestao.unidade.id, gestao.unidade.nome, operador.login);
    }

    private SenhaTemporariaResponse gerarSenhaTemporaria(Usuario usuario) {
        String senhaTemporaria = senhaService.gerarTemporaria();
        usuario.senhaHash = senhaService.gerarHash(senhaTemporaria);
        usuario.versaoCredencial++;
        usuario.trocaSenhaObrigatoria = true;
        return new SenhaTemporariaResponse(usuario.login, senhaTemporaria);
    }

    private static Usuario novoSupervisor(Armazem unidade, String nome, String login) {
        Usuario supervisor = new Usuario();
        supervisor.armazem = unidade;
        supervisor.nome = nome;
        supervisor.login = login;
        supervisor.perfil = PerfilUsuario.SUPERVISOR;
        supervisor.ativo = true;
        supervisor.criadoEm = LocalDateTime.now();
        return supervisor;
    }

    /** Exclui a unidade vazia. As dependências operacionais impedem a exclusão. */
    @Transactional
    public void excluir(Long id) {
        Armazem armazem = obter(id);
        try {
            usuarioRepository.excluirPorArmazem(armazem.id);
            armazemRepository.delete("id", armazem.id);
        } catch (org.hibernate.exception.ConstraintViolationException falha) {
            if ("23503".equals(falha.getSQLState())) {
                throw new ConflictException("A unidade possui dependências. Inative a unidade para preservar seu histórico.");
            }
            throw falha;
        }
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
    private String gerarSlug(Armazem armazem, String informado) {
        if (informado != null && !informado.isBlank()) {
            String slug = RotaUnidade.normalizar(informado);
            if (!RotaUnidade.slugDisponivelParaCadastro(slug)) {
                throw new BusinessException("Informe um slug de 1 a 63 caracteres que não use um nome reservado.");
            }
            if (armazemRepository.count("slug", slug) > 0) throw new ConflictException("Este slug já está em uso.");
            return slug;
        }
        String nome = armazem.nomeFantasia == null ? armazem.nome : armazem.nomeFantasia;
        String base = RotaUnidade.normalizar(nome);
        if (base.length() > 54) base = base.substring(0, 54).replaceFirst("-+$", "");
        if (base.isEmpty()) base = "unidade";
        if (RotaUnidade.slugDisponivelParaCadastro(base) && armazemRepository.count("slug", base) == 0) return base;
        return base + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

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
