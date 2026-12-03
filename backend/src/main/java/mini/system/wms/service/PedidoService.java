package mini.system.wms.service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.LockModeType;
import jakarta.transaction.Transactional;

import mini.system.wms.api.dto.pedido.CadastroPedidoRequest;
import mini.system.wms.api.dto.pedido.ImportarCsvResult;
import mini.system.wms.api.dto.pedido.ImportarCsvResult.ErroLinha;
import mini.system.wms.api.dto.pedido.PedidoResponse;
import mini.system.wms.api.dto.pedido.RelatorioPedidoResponse;
import mini.system.wms.entity.EstrategiaPedido;
import mini.system.wms.entity.Pedido;
import mini.system.wms.util.HorarioOperacional;
import mini.system.wms.entity.PedidoItem;
import mini.system.wms.entity.Produto;
import mini.system.wms.entity.enums.ModoBaixa;
import mini.system.wms.entity.enums.OrigemDocumento;
import mini.system.wms.entity.enums.StatusPedido;
import mini.system.wms.entity.enums.TipoPedido;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.CsvImportException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.integracao.IntegracaoEventos;
import mini.system.wms.integracao.IntegracaoTipos.Evento;
import mini.system.wms.repository.PedidoRepository;
import mini.system.wms.repository.PedidoRepository.TipoBalanco;
import mini.system.wms.repository.ProdutoRepository;

/**
 * Serviço de pedidos. {@code criar} lê a estratégia de pedido, gera o número,
 * fotografa (snapshot) o {@code modoBaixa} e aplica o efeito de estoque:
 * RESERVA por item (status RESERVADO) ou SAIDA por item (status BAIXADO).
 * {@code cancelar} grava movimentações compensatórias (origemTipo=PEDIDO). O
 * relatório físico-vs-virtual exclui pedidos CANCELADO (AC-12).
 *
 * <p>Operações multi-item pré-travam os produtos distintos em ordem crescente
 * de id via {@link MovimentacaoEstoqueService#lockProdutos} (defesa primária de
 * deadlock, MEDIUM-1).</p>
 */
@ApplicationScoped
public class PedidoService {
    @jakarta.inject.Inject DadosMestresService entidades;
    @jakarta.inject.Inject EnderecamentoService enderecamento;
    @jakarta.inject.Inject LoteEstoqueService lotes;

    private final PedidoRepository repository;
    private final ProdutoRepository produtoRepository;
    private final MovimentacaoEstoqueService movimentacaoService;
    private final EstrategiaService estrategiaService;
    private final PedidoNumeroGenerator numeroGenerator;
    @Inject IntegracaoEventos integracoes;

    public PedidoService(PedidoRepository repository,
                         ProdutoRepository produtoRepository,
                         MovimentacaoEstoqueService movimentacaoService,
                         EstrategiaService estrategiaService,
                         PedidoNumeroGenerator numeroGenerator) {
        this.repository = repository;
        this.produtoRepository = produtoRepository;
        this.movimentacaoService = movimentacaoService;
        this.estrategiaService = estrategiaService;
        this.numeroGenerator = numeroGenerator;
    }

    /**
     * Lista pedidos, opcionalmente filtrando por tipo e/ou período [inicio, fim].
     */
    public List<Pedido> listar(TipoPedido tipo, LocalDate inicio, LocalDate fim, StatusPedido status) {
        return consultarPedidos(tipo, inicio, fim, status, null, false).list();
    }

    public mini.system.wms.api.dto.PaginaConsulta<Pedido> listarPagina(TipoPedido tipo, LocalDate inicio, LocalDate fim,
            StatusPedido status, String busca, int pagina, int limite) {
        return mini.system.wms.api.dto.PaginaConsulta.consultar(
                consultarPedidos(tipo, inicio, fim, status, busca, true), pagina, limite);
    }

    private io.quarkus.hibernate.orm.panache.PanacheQuery<Pedido> consultarPedidos(TipoPedido tipo, LocalDate inicio,
            LocalDate fim, StatusPedido status, String busca, boolean ordenar) {
        StringBuilder query = new StringBuilder("1 = 1");
        List<Object> params = new ArrayList<>();
        if (tipo != null) {
            query.append(" and tipo = ?").append(params.size() + 1);
            params.add(tipo);
        }
        if (status != null) {
            query.append(" and status = ?").append(params.size() + 1);
            params.add(status);
        }
        if (inicio != null) {
            query.append(" and data >= ?").append(params.size() + 1);
            params.add(inicio);
        }
        if (fim != null) {
            query.append(" and data <= ?").append(params.size() + 1);
            params.add(fim);
        }
        var termo = mini.system.wms.api.dto.PaginaConsulta.padraoBusca(busca);
        if (termo != null) {
            int indice = params.size() + 1;
            query.append("""
                     and (cast(function('pontewms_busca', numero) as String) like ?%1$d escape '!'
                       or cast(function('pontewms_busca', cliente) as String) like ?%1$d escape '!'
                       or cast(function('pontewms_busca', numeroExterno) as String) like ?%1$d escape '!')
                    """.formatted(indice));
            params.add(termo);
        }
        if (ordenar) query.append(" order by id desc");
        return repository.find(query.toString(), params.toArray());
    }

    public Pedido get(Long id) {
        Pedido entity = repository.findById(id);
        if (entity == null) {
            throw new EntityNotFoundException("Pedido não encontrado: " + id);
        }
        return entity;
    }

    /**
     * Cria um pedido: gera número via estratégia, fotografa o modo de baixa e
     * aplica o efeito de estoque por item (RESERVA -> RESERVADO, BAIXA_DIRETA ->
     * BAIXADO). Quantidade acima do disponível/físico -> 422, nada persistido
     * (AC-7). Produto inexistente -> 404.
     */
    @Transactional
    public Pedido criar(CadastroPedidoRequest request) {
        repository.getEntityManager().createNativeQuery("""
                select 1 from pg_advisory_xact_lock(hashtextextended(
                    'pontewms:numero-pedido:' || coalesce(current_setting('pontewms.armazem_id', true), ''), 0))
                """).getSingleResult();
        EstrategiaPedido estrategia = estrategiaService.getPedido();
        TipoPedido tipo = request.tipo();

        Pedido entity = new Pedido();
        entity.criadoEm = HorarioOperacional.agora();
        entity.tipo = tipo;
        entity.numero = numeroGenerator.gerar(estrategia, tipo);
        entity.clienteId = request.clienteId();
        entity.cliente = request.clienteId() == null ? request.cliente()
                : entidades.nomeAtivo(request.clienteId(), DadosMestresService.Papel.CLIENTE);
        // plataforma/numeroExterno só fazem sentido para pedido virtual.
        entity.plataforma = tipo == TipoPedido.VIRTUAL ? request.plataforma() : null;
        entity.numeroExterno = tipo == TipoPedido.VIRTUAL ? request.numeroExterno() : null;
        entity.data = entity.criadoEm.toLocalDate();
        entity.canalOperacional = request.canalOperacional();
        entity.modoBaixa = estrategiaService.modoBaixa(estrategia.modoBaixa, request.canalOperacional());
        entity.fluxoSaida = estrategiaService.fluxoSaida(request.canalOperacional());
        // Define o status ANTES do persist: a coluna status é NOT NULL, e o
        // persist dispara o INSERT imediatamente. O status definitivo (RESERVADO
        // ou BAIXADO) depende do modo de baixa e é confirmado logo abaixo.
        entity.status = entity.modoBaixa == ModoBaixa.RESERVA
                ? StatusPedido.RESERVADO
                : StatusPedido.BAIXADO;

        movimentacaoService.lockProdutos(request.itens().stream().map(CadastroPedidoRequest.ItemRequest::produtoId).toList());
        for (CadastroPedidoRequest.ItemRequest itemReq : request.itens()) {
            Produto produto = resolverProduto(itemReq.produtoId());
            PedidoItem item = new PedidoItem();
            item.pedido = entity;
            item.produto = produto;
            item.quantidade = itemReq.quantidade();
            // Snapshot do valor unitário vigente do produto.
            item.valorUnitario = produto.precoVenda;
            entity.itens.add(item);
        }
        if (entity.fluxoSaida != mini.system.wms.entity.enums.FluxoSaida.BALCAO
                && entity.itens.stream().anyMatch(item -> item.produto.controlaLote)) {
            entity.modoBaixa = ModoBaixa.RESERVA;
            entity.status = StatusPedido.RESERVADO;
        }
        repository.persist(entity);

        UUID transacaoId = UUID.randomUUID();
        if (entity.modoBaixa == ModoBaixa.RESERVA) {
            for (PedidoItem item : entity.itens) {
                movimentacaoService.registrarReserva(item.produto.id, item.quantidade,
                        OrigemDocumento.PEDIDO, entity.id, entity.numero,
                        "Reserva do pedido " + entity.numero, transacaoId);
            }
            entity.status = StatusPedido.RESERVADO;
        } else {
            for (PedidoItem item : entity.itens) {
                movimentacaoService.registrarSaida(item.produto.id, item.quantidade,
                        OrigemDocumento.PEDIDO, entity.id, entity.numero,
                        "Baixa direta do pedido " + entity.numero, transacaoId);
            }
            entity.status = StatusPedido.BAIXADO;
        }
        integracoes.emitir(Evento.PEDIDO_CRIADO, PedidoResponse.from(entity));
        return entity;
    }

    @Transactional
    public Pedido confirmarIntegracao(Long id) {
        Pedido pedido = repository.findById(id, LockModeType.PESSIMISTIC_WRITE);
        if (pedido == null) throw new EntityNotFoundException("Pedido não encontrado: " + id);
        if (pedido.status == StatusPedido.CANCELADO) throw new ConflictException("O pedido está cancelado.");
        if (pedido.confirmadoIntegracaoEm == null) {
            pedido.confirmadoIntegracaoEm = java.time.Instant.now();
            integracoes.emitir(Evento.PEDIDO_CONFIRMADO, PedidoResponse.from(pedido));
        }
        return pedido;
    }

    /**
     * Importa um pedido a partir de um corpo CSV (§2.7). Uma linha
     * {@code codigoProduto,quantidade}; uma linha de cabeçalho é tolerada e
     * ignorada. O import é atômico: qualquer linha inválida (código
     * desconhecido, nº de colunas errado, quantidade não numérica ou não
     * positiva) OU corpo vazio/sem linhas válidas rejeita todo o import
     * (rollback) e reporta todas as linhas problemáticas.
     *
     * <p>NIT-1: {@code tipo} é obrigatório e validado AQUI no serviço — nulo ->
     * {@link BusinessException} (422, corpo uniforme), em vez de deixar a
     * conversão crua de enum gerar 400/404. {@code cliente} é opcional;
     * {@code plataforma} é opcional e ignorada para pedido FISICO.</p>
     */
    @Transactional
    public ImportarCsvResult importarCsv(String csvBody, TipoPedido tipo, String cliente, String plataforma) {
        return importarCsv(csvBody, tipo, cliente, plataforma, null);
    }

    @Transactional
    public ImportarCsvResult importarCsv(String csvBody, TipoPedido tipo, String cliente, String plataforma,
            mini.system.wms.entity.enums.CanalPedido canal) {
        if (tipo == null) {
            throw new BusinessException("O tipo do pedido é obrigatório (FISICO ou VIRTUAL).");
        }

        List<ErroLinha> erros = new ArrayList<>();
        List<CadastroPedidoRequest.ItemRequest> itens = new ArrayList<>();

        int numeroLinha = 0;
        try (BufferedReader reader = new BufferedReader(new StringReader(csvBody == null ? "" : csvBody))) {
            String linha;
            while ((linha = reader.readLine()) != null) {
                numeroLinha++;
                String conteudo = linha.trim();
                if (conteudo.isEmpty()) {
                    continue;
                }
                // Tolera e ignora uma linha de cabeçalho.
                if (numeroLinha == 1 && isCabecalho(conteudo)) {
                    continue;
                }
                String[] colunas = conteudo.split(",");
                if (colunas.length != 2) {
                    erros.add(new ErroLinha(numeroLinha,
                            "Número de colunas inválido (esperado codigoProduto,quantidade)."));
                    continue;
                }
                String codigo = colunas[0].trim();
                int quantidade;
                try {
                    quantidade = Integer.parseInt(colunas[1].trim());
                } catch (NumberFormatException e) {
                    erros.add(new ErroLinha(numeroLinha, "Quantidade não numérica: " + colunas[1].trim()));
                    continue;
                }
                if (quantidade <= 0) {
                    erros.add(new ErroLinha(numeroLinha, "Quantidade deve ser positiva: " + quantidade));
                    continue;
                }
                Produto produto = produtoRepository.findByCodigo(codigo).orElse(null);
                if (produto == null) {
                    erros.add(new ErroLinha(numeroLinha, "Produto não encontrado para o código: " + codigo));
                    continue;
                }
                itens.add(new CadastroPedidoRequest.ItemRequest(produto.id, quantidade));
            }
        } catch (IOException e) {
            // StringReader não lança IOException na prática; defensivo.
            throw new BusinessException("Falha ao ler o conteúdo CSV: " + e.getMessage());
        }

        if (itens.isEmpty() && erros.isEmpty()) {
            erros.add(new ErroLinha(0, "CSV vazio ou sem linhas de item válidas."));
        }

        // Import atômico: qualquer erro rejeita tudo (rollback).
        if (!erros.isEmpty()) {
            throw new CsvImportException(erros);
        }

        String plataformaEfetiva = tipo == TipoPedido.VIRTUAL ? plataforma : null;
        CadastroPedidoRequest request = new CadastroPedidoRequest(
                tipo, cliente, plataformaEfetiva, null, itens, canal);
        Pedido pedido = criar(request);
        return new ImportarCsvResult(true, pedido.id, pedido.numero, itens.size(), List.of());
    }

    /**
     * Cancela um pedido. Permitido apenas de RESERVADO/BAIXADO -> CANCELADO;
     * EXPEDIDO ou já CANCELADO -> 409 (AC-15). Grava compensação por item:
     * LIBERACAO_RESERVA (quando reservado) ou ENTRADA (quando baixa direta),
     * origemTipo=PEDIDO (§2.5/AC-13).
     */
    @Transactional
    public Pedido cancelar(Long id) {
        Pedido pedido = repository.findById(id, LockModeType.PESSIMISTIC_WRITE);
        if (pedido == null) throw new EntityNotFoundException("Pedido não encontrado: " + id);
        return cancelar(pedido);
    }

    @Transactional
    public Pedido cancelarReserva(Long id) {
        Pedido pedido = repository.findById(id, LockModeType.PESSIMISTIC_WRITE);
        if (pedido == null) throw new EntityNotFoundException("Reserva não encontrada: " + id);
        if (pedido.status != StatusPedido.RESERVADO) throw new ConflictException("O pedido não possui uma reserva ativa.");
        return cancelar(pedido);
    }

    private Pedido cancelar(Pedido entity) {
        if (entity.status == StatusPedido.EXPEDIDO || entity.status == StatusPedido.CANCELADO) {
            throw new ConflictException("Pedido não pode ser cancelado no status " + entity.status);
        }
        boolean pendente = !repository.getEntityManager().createQuery("""
                select d.id from DivergenciaSeparacao d where d.pedido.id = :id and d.decisao is null
                """, Long.class).setParameter("id", entity.id).setMaxResults(1).getResultList().isEmpty();
        if (pendente) throw new ConflictException("Resolva a divergência com o supervisor antes de cancelar.");
        UUID transacaoId = UUID.randomUUID();
        lockItens(entity);
        if (entity.status == StatusPedido.RESERVADO) {
            for (PedidoItem item : entity.itens) {
                if (item.quantidade == 0) continue;
                movimentacaoService.liberarReserva(item.produto.id, item.quantidade,
                        OrigemDocumento.PEDIDO, entity.id, entity.numero,
                        "Cancelamento do pedido " + entity.numero, transacaoId);
            }
        } else { // BAIXADO
            for (PedidoItem item : entity.itens) {
                if (item.quantidade == 0) continue;
                movimentacaoService.registrarEntrada(item.produto.id, item.quantidade,
                        OrigemDocumento.PEDIDO, entity.id, entity.numero,
                        "Cancelamento do pedido " + entity.numero, transacaoId);
            }
        }
        if (enderecamento != null) enderecamento.cancelarReserva(entity.id);
        if (lotes != null) lotes.liberar(entity.id);
        entity.status = StatusPedido.CANCELADO;
        return entity;
    }

    /**
     * Relatório físico-vs-virtual no período [inicio, fim], contando apenas
     * pedidos efetivos (RESERVADO, BAIXADO, EXPEDIDO); CANCELADO é excluído
     * (AC-12).
     */
    public RelatorioPedidoResponse relatorio(LocalDate inicio, LocalDate fim) {
        long qtdFisico = 0;
        long totalUnidadesFisico = 0;
        long qtdVirtual = 0;
        long totalUnidadesVirtual = 0;
        for (TipoBalanco balanco : repository.countByTipoAndPeriodo(inicio, fim)) {
            if (balanco.tipo() == TipoPedido.FISICO) {
                qtdFisico = balanco.qtdPedidos();
                totalUnidadesFisico = balanco.totalUnidades();
            } else if (balanco.tipo() == TipoPedido.VIRTUAL) {
                qtdVirtual = balanco.qtdPedidos();
                totalUnidadesVirtual = balanco.totalUnidades();
            }
        }
        return new RelatorioPedidoResponse(
                qtdFisico, totalUnidadesFisico, qtdVirtual, totalUnidadesVirtual, inicio, fim);
    }

    private boolean isCabecalho(String conteudo) {
        String[] colunas = conteudo.split(",");
        if (colunas.length != 2) {
            return false;
        }
        // Cabeçalho = segunda coluna não numérica (ex.: "codigoProduto,quantidade").
        try {
            Integer.parseInt(colunas[1].trim());
            return false;
        } catch (NumberFormatException e) {
            return true;
        }
    }

    private void lockItens(Pedido entity) {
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
