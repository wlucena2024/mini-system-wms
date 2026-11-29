package mini.system.wms.service;

import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import mini.system.wms.api.dto.recebimento.CadastroRecebimentoRequest;
import mini.system.wms.entity.Produto;
import mini.system.wms.entity.Recebimento;
import mini.system.wms.entity.RecebimentoItem;
import mini.system.wms.entity.enums.OrigemDocumento;
import mini.system.wms.entity.enums.StatusRecebimento;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.repository.ProdutoRepository;
import mini.system.wms.repository.RecebimentoRepository;

/**
 * Serviço de recebimentos. Confirmar gera ENTRADA por item, eleva o saldo
 * físico e atualiza o valor unitário do produto com o valor da nota; cancelar (quando confirmado) grava SAIDA compensatória por item
 * (origemTipo=RECEBIMENTO), sem editar saldos silenciosamente (§2.5/AC-13).
 *
 * <p>Operações multi-item pré-travam os produtos distintos em ordem crescente
 * de id via {@link MovimentacaoEstoqueService#lockProdutos} (defesa primária de
 * deadlock, MEDIUM-1).</p>
 */
@ApplicationScoped
public class RecebimentoService {

    private final RecebimentoRepository repository;
    private final ProdutoRepository produtoRepository;
    private final MovimentacaoEstoqueService movimentacaoService;
    private final EstrategiaService estrategiaService;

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
        entity.fornecedor = request.fornecedor();
        entity.data = request.data() != null ? request.data() : LocalDate.now();
        entity.status = StatusRecebimento.RASCUNHO;

        for (CadastroRecebimentoRequest.ItemRequest itemReq : request.itens()) {
            Produto produto = resolverProduto(itemReq.produtoId());
            RecebimentoItem item = new RecebimentoItem();
            item.recebimento = entity;
            item.produto = produto;
            item.quantidade = itemReq.quantidade();
            // Valor da nota; se não vier, usa o valor unitário atual do produto.
            item.valorUnitario = (itemReq.valorUnitario() != null
                    ? itemReq.valorUnitario()
                    : produto.valorUnitario).setScale(2, RoundingMode.HALF_UP);
            entity.itens.add(item);
        }
        repository.persist(entity);

        if (estrategiaService.getRecebimento().autoConfirmar) {
            aplicarConfirmacao(entity);
        }
        return entity;
    }

    /**
     * Confirma um recebimento em RASCUNHO: gera ENTRADA por item e eleva o saldo
     * físico. Já CONFIRMADO/CANCELADO -> 409 (AC-4).
     */
    @Transactional
    public Recebimento confirmar(Long id) {
        Recebimento entity = get(id);
        aplicarConfirmacao(entity);
        return entity;
    }

    /**
     * Cancela um recebimento. Se estava CONFIRMADO, grava SAIDA compensatória
     * por item (origemTipo=RECEBIMENTO); se a SAIDA deixaria o saldo físico
     * negativo (estoque já expedido) -> 409, nada persistido (§2.5). Já
     * CANCELADO -> 409.
     */
    @Transactional
    public Recebimento cancelar(Long id) {
        Recebimento entity = get(id);
        if (entity.status == StatusRecebimento.CANCELADO) {
            throw new ConflictException("Recebimento já está cancelado: " + id);
        }
        if (entity.status == StatusRecebimento.CONFIRMADO) {
            UUID transacaoId = UUID.randomUUID();
            lockItens(entity);
            for (RecebimentoItem item : entity.itens) {
                movimentacaoService.registrarSaida(item.produto.id, item.quantidade,
                        OrigemDocumento.RECEBIMENTO, entity.id, null,
                        "Cancelamento do recebimento " + entity.id, transacaoId);
            }
        }
        entity.status = StatusRecebimento.CANCELADO;
        return entity;
    }

    private void aplicarConfirmacao(Recebimento entity) {
        if (entity.status != StatusRecebimento.RASCUNHO) {
            throw new ConflictException(
                    "Recebimento não pode ser confirmado no status " + entity.status);
        }
        UUID transacaoId = UUID.randomUUID();
        lockItens(entity);
        for (RecebimentoItem item : entity.itens) {
            movimentacaoService.registrarEntrada(item.produto.id, item.quantidade,
                    OrigemDocumento.RECEBIMENTO, entity.id, null,
                    "Confirmação do recebimento " + entity.id, transacaoId);
            // O valor da nota passa a ser o valor unitário vigente do produto.
            item.produto.valorUnitario = item.valorUnitario;
        }
        entity.status = StatusRecebimento.CONFIRMADO;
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
