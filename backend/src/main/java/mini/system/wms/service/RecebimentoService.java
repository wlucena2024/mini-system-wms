package mini.system.wms.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.LockModeType;
import jakarta.transaction.Transactional;

import mini.system.wms.api.dto.recebimento.CadastroRecebimentoRequest;
import mini.system.wms.api.dto.recebimento.RecebimentoResponse;
import mini.system.wms.entity.Produto;
import mini.system.wms.entity.ProdutoEmbalagem;
import mini.system.wms.entity.LeituraRecebimento;
import mini.system.wms.entity.Recebimento;
import mini.system.wms.util.HorarioOperacional;
import mini.system.wms.entity.RecebimentoItem;
import mini.system.wms.entity.enums.OrigemDocumento;
import mini.system.wms.entity.enums.StatusRecebimento;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.integracao.IntegracaoEventos;
import mini.system.wms.integracao.IntegracaoTipos.Evento;
import mini.system.wms.repository.ProdutoRepository;
import mini.system.wms.repository.RecebimentoRepository;

/**
 * Serviço de recebimentos. A confirmação gera entradas e a reabertura grava estornos.
 *
 * <p>Operações multi-item pré-travam os produtos distintos em ordem crescente
 * de id via {@link MovimentacaoEstoqueService#lockProdutos} (defesa primária de
 * deadlock, MEDIUM-1).</p>
 */
@ApplicationScoped
public class RecebimentoService {
    @jakarta.inject.Inject DadosMestresService entidades;
    @jakarta.inject.Inject PrevisaoRecebimentoService previsoes;
    @jakarta.inject.Inject ArmazenagemService armazenagem;
    @jakarta.inject.Inject
    mini.system.wms.security.ArmazemAutenticado autenticado;


    private final RecebimentoRepository repository;
    private final ProdutoRepository produtoRepository;
    private final MovimentacaoEstoqueService movimentacaoService;
    private final EstrategiaService estrategiaService;
    @Inject IntegracaoEventos integracoes;

    public RecebimentoService(RecebimentoRepository repository,
                              ProdutoRepository produtoRepository,
                              MovimentacaoEstoqueService movimentacaoService,
                              EstrategiaService estrategiaService) {
        this.repository = repository;
        this.produtoRepository = produtoRepository;
        this.movimentacaoService = movimentacaoService;
        this.estrategiaService = estrategiaService;
    }

    public List<Recebimento> listar() {
        return repository.listAll();
    }

    public Recebimento get(Long id) {
        Recebimento entity = repository.findById(id);
        if (entity == null) {
            throw new EntityNotFoundException("Recebimento não encontrado: " + id);
        }
        return entity;
    }

    /**
     * Cria um recebimento em RASCUNHO. Se a estratégia de recebimento tiver
     * {@code autoConfirmar} ativo, delega à MESMA lógica de {@link #confirmar}
     * dentro da mesma transação de criação — garantindo um único caminho de
     * código ENTRADA e a mesma rastreabilidade (NFR-3) seja a confirmação
     * manual ou automática.
     */
    @Transactional
    public Recebimento criar(CadastroRecebimentoRequest request) {
        Recebimento entity = new Recebimento();
        entity.conferenciaObrigatoria = estrategiaService.coletorRecebimentoAtivo();
        entity.status = StatusRecebimento.RASCUNHO;
        preencher(entity, request);
        repository.persist(entity);

        integracoes.emitir(Evento.RECEBIMENTO_CRIADO, RecebimentoResponse.from(entity));
        return entity;
    }

    /**
     * Confirma um recebimento em RASCUNHO: gera ENTRADA por item e eleva o saldo
     * físico. Já CONFIRMADO/CANCELADO -> 409 (AC-4).
     */
    @Transactional
    public Recebimento confirmar(Long id) {
        Recebimento entity = bloquear(id);
        if (conferenciaObrigatoria(entity) && (entity.notaFiscal == null || !conferenciaCompleta(entity))) {
            throw new ConflictException("Conclua a conferência pelo coletor. Entradas sem nota exigem aprovação do supervisor.");
        }
        aplicarConfirmacao(entity);
        return entity;
    }

    @Transactional
    public Recebimento confirmarDivergencia(Long id, Map<Long, Integer> quantidades, String motivo, String supervisor) {
        Recebimento entity = bloquear(id);
        exigirRascunho(entity);
        if (quantidades.size() != entity.itens.size() || entity.itens.stream().anyMatch(item ->
                quantidades.get(item.id) == null || quantidades.get(item.id) < 0)) {
            throw new BusinessException("Informe a quantidade física de cada item da nota.");
        }
        if ((entity.notaFiscal != null || !conferenciaObrigatoria(entity))
                && entity.itens.stream().allMatch(item -> quantidades.get(item.id) == item.quantidade)) {
            throw new BusinessException("As quantidades informadas não apresentam divergência.");
        }
        if (quantidades.values().stream().allMatch(quantidade -> quantidade == 0)) {
            throw new BusinessException("Para uma nota sem mercadoria recebida, use o cancelamento.");
        }
        entity.motivoDivergencia = motivo.strip();
        entity.divergenciaAprovadaPor = supervisor;
        entity.itens.forEach(item -> item.quantidadeRecebida = quantidades.get(item.id));
        aplicarConfirmacao(entity);
        return entity;
    }

    @Transactional
    public Recebimento retomar(Long id) {
        Recebimento entity = bloquear(id);
        if (entity.status != StatusRecebimento.CANCELADO) {
            throw new ConflictException("Apenas recebimentos cancelados podem ser retomados.");
        }
        if (entity.previsaoId != null) previsoes.exigirAberta(entity.previsaoId);
        entity.status = StatusRecebimento.RASCUNHO;
        return entity;
    }

    @Transactional
    public Recebimento cancelar(Long id) {
        Recebimento entity = bloquear(id);
        exigirRascunho(entity);
        entity.status = StatusRecebimento.CANCELADO;
        return entity;
    }

    @Transactional
    public Recebimento editar(Long id, CadastroRecebimentoRequest request) {
        Recebimento entity = bloquear(id);
        exigirRascunho(entity);
        preencher(entity, request);
        return entity;
    }

    @Transactional
    public Recebimento reabrir(Long id, String autorizacao) {
        Recebimento entity = bloquear(id);
        if (entity.status != StatusRecebimento.CONFIRMADO) {
            throw new ConflictException("Apenas recebimentos confirmados podem ser reabertos.");
        }
        if (entity.previsaoId != null) previsoes.exigirAberta(entity.previsaoId);
        lockItens(entity);
        UUID transacaoId = UUID.randomUUID();
        for (RecebimentoItem item : entity.itens) {
            if (item.quantidadeEfetiva() > 0) {
                movimentacaoService.estornarRecebimento(item.produto.id, item.quantidadeEfetiva(),
                        entity.id, entity.notaFiscal, autorizacao, transacaoId, item.custoUnitario, item.codigoLote);
            }
            item.quantidadeRecebida = null;
            item.quantidadeConferida = 0;
        }
        entity.status = StatusRecebimento.RASCUNHO;
        entity.motivoDivergencia = null;
        entity.confirmadoEm = null;
        entity.confirmadoPorId = null;
        entity.divergenciaAprovadaPor = null;
        entity.leituras.clear();
        armazenagem.estornar(entity.id);
        return entity;
    }

    private Recebimento bloquear(Long id) {
        Recebimento entity = repository.findById(id, LockModeType.PESSIMISTIC_WRITE);
        if (entity == null) throw new EntityNotFoundException("Recebimento não encontrado: " + id);
        return entity;
    }

    private void exigirRascunho(Recebimento entity) {
        if (entity.status != StatusRecebimento.RASCUNHO) {
            throw new ConflictException("A ação exige um recebimento em rascunho.");
        }
    }

    private void preencher(Recebimento entity, CadastroRecebimentoRequest request) {
        String fornecedor = request.fornecedor() == null ? "" : request.fornecedor().strip();
        Long fornecedorId = request.fornecedorId();
        if (request.previsaoId() != null) {
            var vinculo = previsoes.exigirAberta(request.previsaoId());
            if (fornecedorId != null && !fornecedorId.equals(vinculo.fornecedorId())) {
                throw new ConflictException("O fornecedor deve ser o mesmo da previsão.");
            }
            fornecedorId = vinculo.fornecedorId();
            fornecedor = vinculo.fornecedor();
        } else if (fornecedorId != null) {
            fornecedor = fornecedorId.equals(entity.fornecedorId) ? entity.fornecedor
                    : entidades.nomeAtivo(fornecedorId, DadosMestresService.Papel.FORNECEDOR);
        }
        if (fornecedorId != null || !java.util.Objects.equals(fornecedor, entity.fornecedor)) {
            entity.fornecedorId = fornecedorId;
        }
        entity.previsaoId = request.previsaoId();
        String nota = request.notaFiscal() == null ? entity.notaFiscal : request.notaFiscal().strip().toUpperCase(Locale.ROOT);
        if (nota != null && !nota.isEmpty()) {
            if (fornecedor.isEmpty()) throw new BusinessException("Informe o fornecedor da nota fiscal.");
            var candidatas = fornecedorId == null
                    ? repository.find("lower(trim(fornecedor)) = lower(?1) and notaFiscal = ?2", fornecedor, nota)
                    : repository.find("(fornecedorId = ?1 or lower(trim(fornecedor)) = lower(?2)) and notaFiscal = ?3",
                            fornecedorId, fornecedor, nota);
            boolean duplicada = candidatas.list().stream().anyMatch(outra -> !outra.id.equals(entity.id));
            if (duplicada) {
                throw new ConflictException("Já existe um recebimento para esta nota fiscal e fornecedor.");
            }
        }
        entity.fornecedor = fornecedor;
        entity.notaFiscal = nota == null || nota.isEmpty() ? null : nota;
        entity.data = request.data() != null ? request.data() : LocalDate.now();
        entity.itens.clear();
        entity.leituras.clear();

        movimentacaoService.lockProdutos(request.itens().stream().map(CadastroRecebimentoRequest.ItemRequest::produtoId).toList());
        for (CadastroRecebimentoRequest.ItemRequest itemReq : request.itens()) {
            Produto produto = resolverProduto(itemReq.produtoId());
            RecebimentoItem item = new RecebimentoItem();
            item.recebimento = entity;
            item.produto = produto;
            item.quantidade = itemReq.quantidade();
            // Valor da nota; se não vier, usa o valor unitário atual do produto.
            item.custoUnitario = itemReq.custoUnitario();
            item.codigoLote = LoteEstoqueService.normalizar(itemReq.codigoLote());
            item.validade = itemReq.validade();
            LoteEstoqueService.validarRastreio(produto.controlaLote, item.codigoLote, item.validade);
            entity.itens.add(item);
        }
    }

    @Transactional
    public Recebimento conferir(Long id, String ean13, int variacao) {
        return conferir(id, ean13, variacao, null);
    }

    @Transactional
    public Recebimento conferir(Long id, String ean13, int variacao, String codigoLote) {
        Recebimento entity = bloquearNota(id);
        ProdutoEmbalagem embalagem = entity.itens.stream()
                .flatMap(item -> item.produto.embalagens.stream())
                .filter(item -> ean13.equals(item.ean13))
                .findFirst().orElseThrow(() ->
                    new BusinessException("Este código de barras não corresponde a um produto da nota fiscal."));
        if (variacao == -1) {
            desfazerLeitura(entity, embalagem.produto.id, LoteEstoqueService.normalizar(codigoLote));
            return entity;
        }
        int quantidade = embalagem.fatorConversao;
        String lote = LoteEstoqueService.normalizar(codigoLote);
        List<RecebimentoItem> linhas = linhasDoProduto(entity, embalagem.produto.id, lote);
        if (linhas.isEmpty()) throw new ConflictException("Confirme o lote registrado nesta linha da nota.");
        long faltam = linhas.stream().mapToLong(linha -> linha.quantidade - linha.quantidadeConferida).sum();
        if (faltam < quantidade) {
            throw new ConflictException("Esta leitura soma " + quantidade + " " + embalagem.produto.unidadeMedida.sigla
                    + ", mas faltam apenas " + faltam + " para completar o produto na nota.");
        }
        ajustarConferencia(linhas, quantidade, true);
        LeituraRecebimento leitura = new LeituraRecebimento();
        leitura.recebimento = entity;
        leitura.produto = embalagem.produto;
        leitura.quantidade = quantidade;
        leitura.lidoEm = HorarioOperacional.agora();
        leitura.codigoLote = lote;
        entity.leituras.add(leitura);
        return entity;
    }

    @Transactional
    public Recebimento desfazerLeitura(Long id, Long produtoId) {
        return desfazerLeitura(id, produtoId, null);
    }

    @Transactional
    public Recebimento desfazerLeitura(Long id, Long produtoId, String codigoLote) {
        Recebimento entity = bloquearNota(id);
        desfazerLeitura(entity, produtoId, LoteEstoqueService.normalizar(codigoLote));
        return entity;
    }

    private void desfazerLeitura(Recebimento entity, Long produtoId, String codigoLote) {
        List<RecebimentoItem> linhas = linhasDoProduto(entity, produtoId, codigoLote);
        var ultimaLeitura = entity.leituras.reversed().stream()
                .filter(leitura -> leitura.produto.id.equals(produtoId) && java.util.Objects.equals(leitura.codigoLote, codigoLote))
                .findFirst().orElse(null);
        int quantidade = ultimaLeitura == null ? 1 : ultimaLeitura.quantidade;
        if (linhas.stream().mapToLong(linha -> linha.quantidadeConferida).sum() < quantidade) {
            throw new ConflictException("Este produto não tem uma leitura para desfazer.");
        }
        ajustarConferencia(linhas.reversed(), quantidade, false);
        if (ultimaLeitura != null) entity.leituras.remove(ultimaLeitura);
    }

    private List<RecebimentoItem> linhasDoProduto(Recebimento entity, Long produtoId, String codigoLote) {
        return entity.itens.stream().filter(item -> item.produto.id.equals(produtoId)
                && java.util.Objects.equals(item.codigoLote, codigoLote)).toList();
    }

    private void ajustarConferencia(List<RecebimentoItem> linhas, int quantidade, boolean somar) {
        for (RecebimentoItem linha : linhas) {
            int limite = somar ? linha.quantidade - linha.quantidadeConferida : linha.quantidadeConferida;
            int ajuste = Math.min(quantidade, limite);
            linha.quantidadeConferida += somar ? ajuste : -ajuste;
            quantidade -= ajuste;
            if (quantidade == 0) return;
        }
    }

    @Transactional
    public Recebimento concluirColetor(Long id) {
        Recebimento entity = bloquearNota(id);
        if (!conferenciaCompleta(entity)) {
            throw new ConflictException("Confira todas as quantidades da nota fiscal antes de concluir.");
        }
        aplicarConfirmacao(entity);
        return entity;
    }

    private Recebimento bloquearNota(Long id) {
        Recebimento entity = bloquear(id);
        exigirRascunho(entity);
        if (!conferenciaObrigatoria(entity)) {
            throw new ConflictException("Este recebimento usa conferência manual.");
        }
        if (entity.notaFiscal == null) {
            throw new ConflictException("Informe a nota fiscal do recebimento antes de usar o coletor.");
        }
        return entity;
    }

    public boolean coletorDisponivel() {
        return estrategiaService.coletorRecebimentoAtivo()
                || repository.count("status = ?1 and conferenciaObrigatoria = true", StatusRecebimento.RASCUNHO) > 0;
    }

    public boolean conferenciaObrigatoria(Recebimento recebimento) {
        return recebimento.conferenciaObrigatoria != null
                ? recebimento.conferenciaObrigatoria : estrategiaService.coletorRecebimentoAtivo();
    }

    private boolean conferenciaCompleta(Recebimento entity) {
        return !entity.itens.isEmpty()
                && entity.itens.stream().allMatch(item -> item.quantidadeConferida == item.quantidade);
    }

    private void aplicarConfirmacao(Recebimento entity) {
        if (entity.status != StatusRecebimento.RASCUNHO) {
            throw new ConflictException(
                    "Recebimento não pode ser confirmado no status " + entity.status);
        }
        if (entity.previsaoId != null) previsoes.exigirAberta(entity.previsaoId);
        if (entity.notaFiscal != null && entity.itens.stream()
                .anyMatch(item -> item.quantidadeEfetiva() > 0 && item.custoUnitario == null)) {
            throw new BusinessException("Informe o custo unitário dos itens recebidos da nota fiscal.");
        }
        UUID transacaoId = UUID.randomUUID();
        lockItens(entity);
        for (RecebimentoItem item : entity.itens) {
            if (item.quantidadeEfetiva() == 0) continue;
            String observacao = "Confirmação do recebimento " + entity.id;
            if (entity.motivoDivergencia != null) {
                observacao = "Previsto " + item.quantidade + ", recebido " + item.quantidadeEfetiva()
                        + " | " + entity.divergenciaAprovadaPor + " | " + entity.motivoDivergencia;
            }
            movimentacaoService.registrarRecebimento(item.produto.id, item.quantidadeEfetiva(), item.custoUnitario,
                    entity.id, entity.notaFiscal, observacao, transacaoId, item.codigoLote, item.validade);
        }
        entity.status = StatusRecebimento.CONFIRMADO;
        entity.confirmadoEm = HorarioOperacional.agora();
        entity.confirmadoPorId = autenticado.usuarioIdOuNulo();
        armazenagem.gerar(entity);
        integracoes.emitir(Evento.RECEBIMENTO_CONFIRMADO, RecebimentoResponse.from(entity));
    }

    private void lockItens(Recebimento entity) {
        movimentacaoService.lockProdutos(
                entity.itens.stream().map(i -> i.produto.id).toList());
    }

    private Produto resolverProduto(Long produtoId) {
        Produto produto = produtoRepository.findById(produtoId);
        if (produto == null) {
            throw new EntityNotFoundException("Produto não encontrado: " + produtoId);
        }
        return produto;
    }
}
