package mini.system.wms.service;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.LockModeType;
import jakarta.transaction.Transactional;

import mini.system.wms.api.dto.expedicao.CadastroExpedicaoRequest;
import mini.system.wms.entity.Expedicao;
import mini.system.wms.entity.Pedido;
import mini.system.wms.entity.PedidoItem;
import mini.system.wms.api.dto.expedicao.EdicaoExpedicaoRequest;
import mini.system.wms.entity.enums.OrigemDocumento;
import mini.system.wms.entity.enums.EtapaSaida;
import mini.system.wms.entity.enums.StatusExpedicao;
import mini.system.wms.entity.enums.StatusPedido;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.repository.ExpedicaoRepository;
import mini.system.wms.repository.PedidoRepository;

/**
 * Serviço de expedições vinculadas a pedidos.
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
    private final EstrategiaService estrategias;
    private final ColetorSaidaService coletor;

    public ExpedicaoService(ExpedicaoRepository repository,
            PedidoRepository pedidoRepository,
            MovimentacaoEstoqueService movimentacaoService, EstrategiaService estrategias, ColetorSaidaService coletor) {
        this.repository = repository;
        this.pedidoRepository = pedidoRepository;
        this.movimentacaoService = movimentacaoService;
        this.estrategias = estrategias;
        this.coletor = coletor;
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
        Pedido pedido = pedidoRepository.findById(request.pedidoId(), LockModeType.PESSIMISTIC_WRITE);
        if (pedido == null) {
            throw new EntityNotFoundException("Pedido não encontrado: " + request.pedidoId());
        }
        exigirPedidoAberto(pedido);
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

    /** Expede e consome o estoque se o pedido tem uma reserva ativa. */
    @Transactional
    public Expedicao expedir(Long id) {
        boolean exigirColetor = estrategias.coletoresSaidaAtivos();
        Expedicao entity = bloquear(id);
        exigirPendente(entity);
        Pedido pedido = bloquearPedido(entity);
        if (pedido.status != StatusPedido.RESERVADO && pedido.status != StatusPedido.BAIXADO) {
            throw new ConflictException("Pedido não pode ser expedido no status " + pedido.status);
        }
        coletor.exigirSemDivergencia(pedido);
        if (exigirColetor) {
            if (pedido.separadoEm == null) {
                throw new ConflictException("Conclua a separação do pedido antes de expedir.");
            }
            coletor.exigirCompleta(pedido, EtapaSaida.EXPEDICAO);
        }

        lockItens(pedido);
        if (pedido.status == StatusPedido.RESERVADO) {
            UUID transacaoId = UUID.randomUUID();
            for (PedidoItem item : pedido.itens) {
                if (item.quantidade == 0) continue;
                movimentacaoService.liberarReserva(item.produto.id, item.quantidade,
                        OrigemDocumento.EXPEDICAO, entity.id, pedido.numero,
                        "Expedição do pedido " + pedido.numero, transacaoId);
                movimentacaoService.registrarSaida(item.produto.id, item.quantidade,
                        OrigemDocumento.EXPEDICAO, entity.id, pedido.numero,
                        "Expedição do pedido " + pedido.numero, transacaoId);
            }
        }
        entity.status = StatusExpedicao.EXPEDIDO;
        pedido.status = StatusPedido.EXPEDIDO;
        return entity;
    }

    @Transactional
    public Expedicao cancelar(Long id) {
        Expedicao entity = bloquear(id);
        exigirPendente(entity);
        entity.status = StatusExpedicao.CANCELADO;
        return entity;
    }

    @Transactional
    public Expedicao retomar(Long id) {
        Expedicao entity = bloquear(id);
        if (entity.status != StatusExpedicao.CANCELADO) {
            throw new ConflictException("Apenas expedições canceladas podem ser retomadas.");
        }
        Pedido pedido = bloquearPedido(entity);
        exigirPedidoAberto(pedido);
        coletor.limparExpedicao(pedido.id);
        entity.status = StatusExpedicao.PENDENTE;
        return entity;
    }

    private void exigirPedidoAberto(Pedido pedido) {
        if (pedido.status != StatusPedido.RESERVADO && pedido.status != StatusPedido.BAIXADO) {
            throw new ConflictException("O pedido já foi encerrado.");
        }
    }

    @Transactional
    public Expedicao editar(Long id, EdicaoExpedicaoRequest request) {
        Expedicao entity = bloquear(id);
        exigirPendente(entity);
        entity.transportadora = request.transportadora();
        entity.observacao = request.observacao();
        return entity;
    }

    @Transactional
    public Expedicao reabrir(Long id, String autorizacao) {
        Expedicao entity = bloquear(id);
        Pedido pedido = bloquearPedido(entity);
        if (entity.status != StatusExpedicao.EXPEDIDO || pedido.status != StatusPedido.EXPEDIDO) {
            throw new ConflictException("Apenas expedições concluídas podem ser reabertas.");
        }

        lockItens(pedido);
        UUID transacaoId = UUID.randomUUID();
        for (PedidoItem item : pedido.itens) {
            if (item.quantidade == 0) continue;
            movimentacaoService.estornarExpedicao(item.produto.id, item.quantidade,
                    entity.id, pedido.id, pedido.numero, autorizacao, transacaoId);
        }
        pedido.status = StatusPedido.RESERVADO;
        entity.status = StatusExpedicao.PENDENTE;
        coletor.limparExpedicao(pedido.id);
        return entity;
    }

    private Expedicao bloquear(Long id) {
        Expedicao entity = repository.findById(id, LockModeType.PESSIMISTIC_WRITE);
        if (entity == null) throw new EntityNotFoundException("Expedição não encontrada: " + id);
        return entity;
    }

    private Pedido bloquearPedido(Expedicao entity) {
        Pedido pedido = entity.pedido;
        pedidoRepository.getEntityManager().refresh(pedido, LockModeType.PESSIMISTIC_WRITE);
        return pedido;
    }

    private void exigirPendente(Expedicao entity) {
        if (entity.status != StatusExpedicao.PENDENTE) {
            throw new ConflictException("A ação exige uma expedição pendente.");
        }
    }

    private void lockItens(Pedido pedido) {
        movimentacaoService.lockProdutos(
                pedido.itens.stream().map(i -> i.produto.id).toList());
    }
}
