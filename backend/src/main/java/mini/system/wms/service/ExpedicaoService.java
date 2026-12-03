package mini.system.wms.service;

import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.LockModeType;
import jakarta.transaction.Transactional;

import mini.system.wms.api.dto.expedicao.CadastroExpedicaoRequest;
import mini.system.wms.api.dto.expedicao.ExpedicaoResponse;
import mini.system.wms.api.dto.expedicao.FaturamentoRequest;
import mini.system.wms.entity.Expedicao;
import mini.system.wms.util.HorarioOperacional;
import mini.system.wms.entity.Pedido;
import mini.system.wms.entity.PedidoItem;
import mini.system.wms.api.dto.expedicao.EdicaoExpedicaoRequest;
import mini.system.wms.entity.enums.OrigemDocumento;
import mini.system.wms.entity.enums.EtapaSaida;
import mini.system.wms.entity.enums.StatusExpedicao;
import mini.system.wms.entity.enums.StatusPedido;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.AcessoNegadoException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.integracao.IntegracaoEventos;
import mini.system.wms.integracao.IntegracaoTipos.Evento;
import mini.system.wms.repository.ExpedicaoRepository;
import mini.system.wms.repository.PedidoRepository;
import mini.system.wms.security.ArmazemAutenticado;

/**
 * Serviço de expedições vinculadas a pedidos.
 *
 * <p>Operações multi-item pré-travam os produtos distintos em ordem crescente
 * de id via {@link MovimentacaoEstoqueService#lockProdutos} (defesa primária de
 * deadlock, MEDIUM-1).</p>
 */
@ApplicationScoped
public class ExpedicaoService {
    @jakarta.inject.Inject DadosMestresService entidades;
    @Inject EnderecamentoService enderecamento;
    @Inject LoteEstoqueService lotes;
    @Inject FilaOperacionalService fila;
    @jakarta.inject.Inject
    mini.system.wms.security.ArmazemAutenticado autenticado;


    private final ExpedicaoRepository repository;
    private final PedidoRepository pedidoRepository;
    private final MovimentacaoEstoqueService movimentacaoService;
    private final EstrategiaService estrategias;
    private final ColetorSaidaService coletor;
    private final CheckoutService checkout;
    @Inject IntegracaoEventos integracoes;
    @Inject ArmazemAutenticado unidade;

    public ExpedicaoService(ExpedicaoRepository repository,
            PedidoRepository pedidoRepository,
            MovimentacaoEstoqueService movimentacaoService, EstrategiaService estrategias, ColetorSaidaService coletor,
            CheckoutService checkout) {
        this.repository = repository;
        this.pedidoRepository = pedidoRepository;
        this.movimentacaoService = movimentacaoService;
        this.estrategias = estrategias;
        this.coletor = coletor;
        this.checkout = checkout;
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

        String nome = request.transportadoraId() == null ? request.transportadora()
                : entidades.nomeAtivo(request.transportadoraId(), DadosMestresService.Papel.TRANSPORTADORA);
        var expedicao = repository.criarPendente(pedido, nome, request.observacao());
        expedicao.transportadoraId = request.transportadoraId();
        return expedicao;
    }

    /** Expede e consome o estoque se o pedido tem uma reserva ativa. */
    @Transactional
    public Expedicao expedir(Long id) {
        Expedicao entity = bloquear(id);
        exigirPendente(entity);
        Pedido pedido = bloquearPedido(entity);
        if (pedido.status != StatusPedido.RESERVADO && pedido.status != StatusPedido.BAIXADO) {
            throw new ConflictException("Pedido não pode ser expedido no status " + pedido.status);
        }
        if (fila != null) fila.exigirResponsavel(pedido.id, FilaOperacionalService.Etapa.EXPEDICAO);
        coletor.exigirSemDivergencia(pedido);
        if (checkout.obrigatorio(pedido)) {
            checkout.exigirConferencia(pedido);
        } else if (estrategias.fluxoSaidaDoPedido(pedido) == mini.system.wms.entity.enums.FluxoSaida.CONFERENCIA_ITEM) {
            if (pedido.separadoEm == null) {
                throw new ConflictException("Conclua a separação do pedido antes de expedir.");
            }
            coletor.exigirCompleta(pedido, EtapaSaida.EXPEDICAO);
        }

        lockItens(pedido);
        if (lotes != null) lotes.exigirPedidoSemBloqueio(pedido.id);
        if (pedido.status == StatusPedido.RESERVADO) {
            if (enderecamento != null) enderecamento.expedir(pedido.id);
            var rastreados = pedido.itens.stream().filter(i -> i.produto.controlaLote && i.quantidade > 0)
                    .collect(java.util.stream.Collectors.toMap(i -> i.produto.id, i -> i.quantidade, Math::addExact));
            rastreados.forEach((produto, quantidade) -> lotes.expedir(pedido.id, entity.id, produto, quantidade));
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
        entity.expedidoEm = HorarioOperacional.agora();
        entity.expedidoPorId = autenticado.usuarioIdOuNulo();
        pedido.status = StatusPedido.EXPEDIDO;
        integracoes.emitir(Evento.EXPEDICAO_CONFIRMADA, ExpedicaoResponse.from(entity));
        return entity;
    }

    @Transactional
    public Expedicao faturar(Long id, FaturamentoRequest nota) {
        if (!unidade.ehArmazem()) throw new AcessoNegadoException("O faturamento de expedição é uma operação de armazém.");
        Expedicao expedicao = bloquear(id);
        exigirPendente(expedicao);
        exigirPedidoAberto(bloquearPedido(expedicao));
        if (expedicao.faturadoEm != null) {
            if (nota.chaveAcesso().equals(expedicao.nfeChave) && nota.numero().equals(expedicao.nfeNumero)
                    && nota.serie().equals(expedicao.nfeSerie)) return expedicao;
            throw new ConflictException("Esta expedição já possui uma nota fiscal registrada.");
        }
        if (repository.count("nfeChave", nota.chaveAcesso()) > 0) {
            throw new ConflictException("Esta chave de NF-e já foi registrada em outra expedição.");
        }
        expedicao.nfeNumero = nota.numero();
        expedicao.nfeSerie = nota.serie();
        expedicao.nfeChave = nota.chaveAcesso();
        expedicao.faturadoEm = java.time.Instant.now();
        integracoes.emitir(Evento.FATURAMENTO_REGISTRADO, ExpedicaoResponse.from(expedicao));
        return expedicao;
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
        checkout.limparLeituras(pedido);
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
        if (request.transportadoraId() != null) {
            if (!request.transportadoraId().equals(entity.transportadoraId)) {
                entity.transportadora = entidades.nomeAtivo(request.transportadoraId(), DadosMestresService.Papel.TRANSPORTADORA);
            }
            entity.transportadoraId = request.transportadoraId();
        } else if (!java.util.Objects.equals(entity.transportadora, request.transportadora())) {
            entity.transportadora = request.transportadora();
            entity.transportadoraId = null;
        }
        entity.observacao = request.observacao();
        return entity;
    }

    @Transactional
    public Expedicao reabrir(Long id, String autorizacao) {
        Expedicao entity = bloquear(id);
        Pedido pedido = bloquearPedido(entity);
        if (!repository.getEntityManager().createNativeQuery("select carga_id from carga_expedicao where expedicao_id = :id")
                .setParameter("id", entity.id).setMaxResults(1).getResultList().isEmpty()) {
            throw new ConflictException("Retire a expedição da carga preparada antes de reabrir.");
        }
        if (!repository.getEntityManager().createNativeQuery("select id from retorno_estoque where pedido_id = :id")
                .setParameter("id", pedido.id).setMaxResults(1).getResultList().isEmpty()) {
            throw new ConflictException("A expedição tem devolução registrada e não pode ser reaberta.");
        }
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
        entity.expedidoEm = null;
        entity.expedidoPorId = null;
        coletor.limparExpedicao(pedido.id);
        checkout.limparLeituras(pedido);
        return entity;
    }

    private Expedicao bloquear(Long id) {
        Expedicao entity = repository.findById(id, LockModeType.PESSIMISTIC_WRITE);
        if (entity == null) throw new EntityNotFoundException("Expedição não encontrada: " + id);
        return entity;
    }

    private Pedido bloquearPedido(Expedicao entity) {
        return pedidoRepository.bloquearAtualizado(entity.pedido);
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
