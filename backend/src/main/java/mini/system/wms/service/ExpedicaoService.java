package mini.system.wms.service;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import mini.system.wms.api.dto.expedicao.CadastroExpedicaoRequest;
import mini.system.wms.entity.Expedicao;
import mini.system.wms.entity.Pedido;
import mini.system.wms.entity.PedidoItem;
import mini.system.wms.entity.enums.ModoBaixa;
import mini.system.wms.entity.enums.OrigemDocumento;
import mini.system.wms.entity.enums.StatusExpedicao;
import mini.system.wms.entity.enums.StatusPedido;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.repository.ExpedicaoRepository;
import mini.system.wms.repository.PedidoRepository;

/**
 * Serviço de expedições (1:1 com pedido). {@code expedir} aplica a regra do
 * {@code modoBaixa} fotografado no pedido; {@code cancelar} faz o inverso exato
 * (§2.5/AC-16), sem editar saldos silenciosamente.
 *
 * <p>Operações multi-item pré-travam os produtos distintos em ordem crescente
 * de id via {@link MovimentacaoEstoqueService#lockProdutos} (defesa primária de
 * deadlock, MEDIUM-1).</p>
 */
@ApplicationScoped
public class ExpedicaoService {

    private final ExpedicaoRepository repository;
    private final PedidoRepository pedidoRepository;
    private final MovimentacaoEstoqueService movimentacaoService;

    public ExpedicaoService(ExpedicaoRepository repository,
            PedidoRepository pedidoRepository,
            MovimentacaoEstoqueService movimentacaoService) {
        this.repository = repository;
        this.pedidoRepository = pedidoRepository;
        this.movimentacaoService = movimentacaoService;
    }

    public List<Expedicao> listar() {
        return repository.listAll();
    }

    public Expedicao get(Long id) {
        Expedicao entity = repository.findById(id);
        if (entity == null) {
            throw new EntityNotFoundException("Expedição não encontrada: " + id);
        }
        return entity;
    }

    /**
     * Cria uma expedição PENDENTE vinculada a um pedido. Pedido inexistente ->
     * 404. Segunda expedição para o mesmo pedido -> 409, garantido pelo guard
     * {@code findByPedidoId} e pelo FK único (NIT-1).
     */
    @Transactional
    public Expedicao criar(CadastroExpedicaoRequest request) {
        Pedido pedido = pedidoRepository.findById(request.pedidoId());
        if (pedido == null) {
            throw new EntityNotFoundException("Pedido não encontrado: " + request.pedidoId());
        }
        repository.findByPedidoId(pedido.id).ifPresent(e -> {
            throw new ConflictException("Pedido já possui expedição: " + pedido.numero);
        });

        Expedicao entity = new Expedicao();
        entity.pedido = pedido;
        entity.data = LocalDate.now();
        entity.status = StatusExpedicao.PENDENTE;
        entity.transportadora = request.transportadora();
        entity.observacao = request.observacao();
        repository.persist(entity);
        return entity;
    }

    /**
     * Expede: aplica a regra do modo de baixa do pedido. RESERVA ->
     * LIBERACAO_RESERVA + SAIDA por item (baixa físico e reservado); BAIXA_DIRETA
     * -> nenhuma alteração de saldo. Pedido -> EXPEDIDO, Expedição -> EXPEDIDO.
     * Status de origem inválido -> 409.
     */
    @Transactional
    public Expedicao expedir(Long id) {
        Expedicao entity = get(id);
        if (entity.status != StatusExpedicao.PENDENTE) {
            throw new ConflictException("Expedição não pode ser expedida no status " + entity.status);
        }
        Pedido pedido = entity.pedido;
        if (pedido.status != StatusPedido.RESERVADO && pedido.status != StatusPedido.BAIXADO) {
            throw new ConflictException("Pedido não pode ser expedido no status " + pedido.status);
        }

        lockItens(pedido);
        if (pedido.modoBaixa == ModoBaixa.RESERVA) {
            UUID transacaoId = UUID.randomUUID();
            for (PedidoItem item : pedido.itens) {
                movimentacaoService.liberarReserva(item.produto.id, item.quantidade,
                        OrigemDocumento.EXPEDICAO, entity.id, pedido.numero,
                        "Expedição do pedido " + pedido.numero, transacaoId);
                movimentacaoService.registrarSaida(item.produto.id, item.quantidade,
                        OrigemDocumento.EXPEDICAO, entity.id, pedido.numero,
                        "Expedição do pedido " + pedido.numero, transacaoId);
            }
        }
        // BAIXA_DIRETA: estoque já foi baixado na criação do pedido; nada a fazer.
        entity.status = StatusExpedicao.EXPEDIDO;
        pedido.status = StatusPedido.EXPEDIDO;
        return entity;
    }

    /**
     * Cancela uma expedição (§2.5/AC-16). EXPEDIDO + RESERVA -> ENTRADA (restaura
     * físico) + RESERVA (restaura reservado, reaplicando o guard A-1; se o
     * estoque foi consumido nesse meio-tempo -> 409, nada persistido),
     * Pedido -> RESERVADO. EXPEDIDO + BAIXA_DIRETA -> ENTRADA por item,
     * Pedido -> BAIXADO. PENDENTE -> nenhuma alteração de saldo, Pedido
     * inalterado. Já CANCELADO -> 409. origemTipo=EXPEDICAO.
     */
    @Transactional
    public Expedicao cancelar(Long id) {
        Expedicao entity = get(id);
        if (entity.status == StatusExpedicao.CANCELADO) {
            throw new ConflictException("Expedição já está cancelada: " + id);
        }
        Pedido pedido = entity.pedido;

        if (entity.status == StatusExpedicao.EXPEDIDO) {
            UUID transacaoId = UUID.randomUUID();
            lockItens(pedido);
            if (pedido.modoBaixa == ModoBaixa.RESERVA) {
                for (PedidoItem item : pedido.itens) {
                    movimentacaoService.registrarEntrada(item.produto.id, item.quantidade,
                            OrigemDocumento.EXPEDICAO, entity.id, pedido.numero,
                            "Cancelamento da expedição do pedido " + pedido.numero, transacaoId);
                    movimentacaoService.registrarReserva(item.produto.id, item.quantidade,
                            OrigemDocumento.EXPEDICAO, entity.id, pedido.numero,
                            "Cancelamento da expedição do pedido " + pedido.numero, transacaoId);
                }
                pedido.status = StatusPedido.RESERVADO;
            } else {
                for (PedidoItem item : pedido.itens) {
                    movimentacaoService.registrarEntrada(item.produto.id, item.quantidade,
                            OrigemDocumento.EXPEDICAO, entity.id, pedido.numero,
                            "Cancelamento da expedição do pedido " + pedido.numero, transacaoId);
                }
                pedido.status = StatusPedido.BAIXADO;
            }
        }
        // PENDENTE: sem efeito de estoque, pedido inalterado.
        entity.status = StatusExpedicao.CANCELADO;
        return entity;
    }

    private void lockItens(Pedido pedido) {
        movimentacaoService.lockProdutos(
                pedido.itens.stream().map(i -> i.produto.id).toList());
    }
}
