package mini.system.wms.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.LockModeType;
import jakarta.transaction.Transactional;
import mini.system.wms.api.dto.cadastroProduto.ProdutoEmbalagemResponse;
import mini.system.wms.api.dto.expedicao.ColetorSaidaResponse;
import mini.system.wms.api.dto.expedicao.ColetorSaidaResponse.Documento;
import mini.system.wms.api.dto.expedicao.ColetorSaidaResponse.Item;
import mini.system.wms.entity.Expedicao;
import mini.system.wms.entity.DivergenciaSeparacao;
import mini.system.wms.entity.LeituraSaida;
import mini.system.wms.entity.Pedido;
import mini.system.wms.entity.Produto;
import mini.system.wms.entity.enums.EtapaSaida;
import mini.system.wms.entity.enums.OrigemDocumento;
import mini.system.wms.entity.enums.StatusExpedicao;
import mini.system.wms.entity.enums.StatusPedido;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.repository.ExpedicaoRepository;
import mini.system.wms.repository.LeituraSaidaRepository;
import mini.system.wms.repository.PedidoRepository;
import mini.system.wms.util.HorarioOperacional;

@ApplicationScoped
public class ColetorSaidaService {
    @jakarta.inject.Inject EnderecamentoService enderecamento;
    @jakarta.inject.Inject LoteEstoqueService lotes;
    @jakarta.inject.Inject FilaOperacionalService fila;
    @jakarta.inject.Inject
    mini.system.wms.security.ArmazemAutenticado autenticado;

    private static final List<StatusPedido> PEDIDOS_ABERTOS = List.of(StatusPedido.RESERVADO, StatusPedido.BAIXADO);

    private final PedidoRepository pedidos;
    private final ExpedicaoRepository expedicoes;
    private final LeituraSaidaRepository leituras;
    private final PedidoService pedidoService;
    private final MovimentacaoEstoqueService estoque;
    private final CheckoutService checkout;
    private final EstrategiaService estrategias;

    public ColetorSaidaService(PedidoRepository pedidos, ExpedicaoRepository expedicoes, LeituraSaidaRepository leituras,
            PedidoService pedidoService, MovimentacaoEstoqueService estoque, CheckoutService checkout,
            EstrategiaService estrategias) {
        this.pedidos = pedidos;
        this.expedicoes = expedicoes;
        this.leituras = leituras;
        this.pedidoService = pedidoService;
        this.estoque = estoque;
        this.checkout = checkout;
        this.estrategias = estrategias;
    }

    public List<Documento> listar(EtapaSaida etapa) {
        if (etapa == EtapaSaida.SEPARACAO) {
            return pedidos.list("separadoEm is null and status in ?1 order by id desc", PEDIDOS_ABERTOS)
                    .stream().filter(this::usarColetor).map(pedido -> documento(pedido, null)).toList();
        }
        return expedicoes.list("status = ?1 and pedido.separadoEm is not null and pedido.status in ?2 order by id desc",
                StatusExpedicao.PENDENTE, PEDIDOS_ABERTOS).stream()
                .filter(expedicao -> usarColetor(expedicao.pedido))
                .map(expedicao -> documento(expedicao.pedido, expedicao)).toList();
    }

    private boolean usarColetor(Pedido pedido) {
        return estrategias.fluxoSaidaDoPedido(pedido) != mini.system.wms.entity.enums.FluxoSaida.BALCAO
                || checkout.obrigatorio(pedido);
    }

    public ColetorSaidaResponse detalhes(EtapaSaida etapa, Long id) {
        return montarResposta(etapa, alvo(etapa, id, false));
    }

    @Transactional
    public ColetorSaidaResponse ler(EtapaSaida etapa, Long id, String codigo) {
        return ler(etapa, id, codigo, null);
    }

    @Transactional
    public ColetorSaidaResponse ler(EtapaSaida etapa, Long id, String codigo, String operador) {
        return ler(etapa, id, codigo, operador, null, null);
    }

    @Transactional
    public ColetorSaidaResponse ler(EtapaSaida etapa, Long id, String codigo, String operador, Long enderecoId, Long saldoLoteId) {
        return ler(etapa, id, codigo, operador, enderecoId, saldoLoteId, null);
    }

    @Transactional
    public ColetorSaidaResponse ler(EtapaSaida etapa, Long id, String codigo, String operador, Long enderecoId,
            Long saldoLoteId, Long produtoEsperado) {
        Alvo alvo = alvo(etapa, id, true);
        if (etapa == EtapaSaida.SEPARACAO && produtoEsperado == null && !pedidos.getEntityManager().createNativeQuery("""
                select 1 from onda_separacao_pedido
                where pedido_id = :pedido and liberado_em is null and caixa_codigo is not null
                """).setParameter("pedido", id).setMaxResults(1).getResultList().isEmpty()) {
            throw new ConflictException("Registre este produto na onda para conferir a etiqueta da caixa.");
        }
        if (fila != null) fila.exigirResponsavel(alvo.pedido.id, FilaOperacionalService.Etapa.valueOf(etapa.name()));
        if (etapa == EtapaSaida.EXPEDICAO) exigirPedidoSemLotesBloqueados(alvo.pedido);
        if (etapa == EtapaSaida.EXPEDICAO && checkout.obrigatorio(alvo.pedido)) {
            checkout.lerVolume(alvo.pedido, codigo, operador);
            return montarResposta(etapa, alvo);
        }
        if (etapa == EtapaSaida.SEPARACAO) exigirSemDivergencia(alvo.pedido);
        var embalagem = alvo.pedido.itens.stream()
                .filter(item -> item.quantidade > 0)
                .flatMap(item -> item.produto.embalagens.stream())
                .filter(item -> codigo.equals(item.ean13)).findFirst()
                .orElseThrow(() -> new BusinessException("Este código de barras não pertence aos produtos do pedido."));
        if (produtoEsperado != null && !produtoEsperado.equals(embalagem.produto.id)) {
            throw new ConflictException("O código lido pertence a outro produto da onda.");
        }
        long conferido = leituras.quantidades(alvo.pedido.id, etapa).getOrDefault(embalagem.produto.id, 0L);
        long previsto = previstos(alvo.pedido).get(embalagem.produto.id).quantidade;
        if (embalagem.fatorConversao > previsto - conferido) {
            throw new ConflictException("Esta leitura soma " + embalagem.fatorConversao + " "
                    + embalagem.produto.unidadeMedida.sigla + ", mas faltam apenas " + (previsto - conferido) + " no pedido.");
        }
        if (etapa == EtapaSaida.SEPARACAO) {
            if (embalagem.produto.controlaLote) {
                lotes.validarSeparacao(alvo.pedido.id, embalagem.produto.id, saldoLoteId, enderecoId, embalagem.fatorConversao);
            } else if (enderecamento != null) {
                enderecamento.validarLeitura(alvo.pedido.id, embalagem.produto.id, enderecoId,
                        embalagem.fatorConversao, previsto, conferido);
            }
        }
        LeituraSaida leitura = new LeituraSaida();
        leitura.pedido = alvo.pedido;
        leitura.produto = embalagem.produto;
        leitura.etapa = etapa;
        leitura.quantidade = embalagem.fatorConversao;
        leitura.lidoEm = HorarioOperacional.agora();
        leitura.enderecoId = etapa == EtapaSaida.SEPARACAO ? enderecoId : null;
        leitura.saldoLoteId = etapa == EtapaSaida.SEPARACAO && embalagem.produto.controlaLote ? saldoLoteId : null;
        leituras.persist(leitura);
        return montarResposta(etapa, alvo);
    }

    @Transactional
    public ColetorSaidaResponse desfazer(EtapaSaida etapa, Long id, Long produtoId) {
        Alvo alvo = alvo(etapa, id, true);
        if (fila != null) fila.exigirResponsavel(alvo.pedido.id, FilaOperacionalService.Etapa.valueOf(etapa.name()));
        if (etapa == EtapaSaida.EXPEDICAO && checkout.obrigatorio(alvo.pedido)) {
            throw new ConflictException("Esta expedição é conferida por volumes.");
        }
        if (etapa == EtapaSaida.SEPARACAO) exigirSemDivergencia(alvo.pedido);
        LeituraSaida ultima = leituras.find("pedido.id = ?1 and etapa = ?2 and produto.id = ?3 order by id desc",
                alvo.pedido.id, etapa, produtoId).firstResultOptional()
                .orElseThrow(() -> new ConflictException("Este produto não tem uma leitura nesta etapa para desfazer."));
        leituras.delete(ultima);
        return montarResposta(etapa, alvo);
    }

    @Transactional
    public void concluirSeparacao(Long pedidoId) {
        Pedido pedido = alvo(EtapaSaida.SEPARACAO, pedidoId, true).pedido;
        if (fila != null) fila.exigirResponsavel(pedido.id, FilaOperacionalService.Etapa.SEPARACAO);
        exigirSemDivergencia(pedido);
        exigirPedidoSemLotesBloqueados(pedido);
        exigirCompleta(pedido, EtapaSaida.SEPARACAO);
        pedido.separadoEm = HorarioOperacional.agora();
        pedido.separadoPorId = autenticado.usuarioIdOuNulo();
    }

    private void exigirPedidoSemLotesBloqueados(Pedido pedido) {
        if (lotes == null) return;
        estoque.lockProdutos(pedido.itens.stream().filter(i -> i.produto.controlaLote)
                .map(i -> i.produto.id).toList());
        lotes.exigirPedidoSemBloqueio(pedido.id);
    }

    public enum Decisao { RETOMAR, CANCELAR, PARCIAL }

    @Transactional
    public ColetorSaidaResponse apontarDivergencia(Long id, String motivo, String operador) {
        Alvo alvo = alvo(EtapaSaida.SEPARACAO, id, true);
        exigirSemDivergencia(alvo.pedido);
        var divergencia = new DivergenciaSeparacao();
        divergencia.pedido = alvo.pedido;
        divergencia.motivo = motivo.strip();
        divergencia.operador = operador;
        divergencia.registradaEm = HorarioOperacional.agora();
        pedidos.getEntityManager().persist(divergencia);
        return montarResposta(EtapaSaida.SEPARACAO, alvo);
    }

    @Transactional
    public void decidirDivergencia(Long id, Decisao decisao, String supervisor) {
        Pedido pedido = alvo(EtapaSaida.SEPARACAO, id, true).pedido;
        var divergencia = pendente(pedido);
        if (divergencia == null) throw new ConflictException("O pedido não tem divergência pendente.");
        divergencia.decisao = decisao.name();
        divergencia.supervisor = supervisor;
        divergencia.decididaEm = HorarioOperacional.agora();
        switch (decisao) {
            case RETOMAR -> { }
            case CANCELAR -> pedidoService.cancelar(id);
            case PARCIAL -> separarParcial(pedido, divergencia);
        }
    }

    private void separarParcial(Pedido pedido, DivergenciaSeparacao divergencia) {
        var conferidas = new LinkedHashMap<>(leituras.quantidades(pedido.id, EtapaSaida.SEPARACAO));
        long lidas = conferidas.values().stream().mapToLong(Long::longValue).sum();
        long solicitadas = pedido.itens.stream().mapToLong(item -> item.quantidade).sum();
        if (lidas == 0 || lidas >= solicitadas) {
            throw new ConflictException("Para aprovar saída parcial, confira pelo menos uma unidade e deixe a falta identificada.");
        }
        estoque.lockProdutos(pedido.itens.stream().map(item -> item.produto.id).toList());
        UUID transacao = UUID.randomUUID();
        for (var item : pedido.itens.stream().sorted(java.util.Comparator.comparing(linha -> linha.id)).toList()) {
            long disponivel = conferidas.getOrDefault(item.produto.id, 0L);
            int aceita = (int) Math.min(disponivel, item.quantidade);
            conferidas.put(item.produto.id, disponivel - aceita);
            int falta = item.quantidade - aceita;
            if (falta == 0) continue;
            String observacao = "Separação parcial " + divergencia.id + " | " + divergencia.supervisor + " | " + divergencia.motivo;
            if (pedido.status == StatusPedido.RESERVADO) {
                estoque.liberarReserva(item.produto.id, falta, OrigemDocumento.PEDIDO, pedido.id, pedido.numero, observacao, transacao);
            } else {
                estoque.registrarEntrada(item.produto.id, falta, OrigemDocumento.PEDIDO, pedido.id, pedido.numero, observacao, transacao);
            }
            item.quantidadeSolicitada = item.quantidade;
            item.quantidade = aceita;
        }
        if (enderecamento != null) enderecamento.ajustarReservaParcial(pedido.id);
        if (lotes != null) {
            lotes.preservarLeituras(pedido.id);
            lotes.exigirPedidoSemBloqueio(pedido.id);
        }
        pedido.separadoEm = HorarioOperacional.agora();
        pedido.separadoPorId = autenticado.usuarioIdOuNulo();
    }

    private DivergenciaSeparacao pendente(Pedido pedido) {
        return pedidos.getEntityManager().createQuery("""
                from DivergenciaSeparacao d where d.pedido = :pedido and d.decisao is null
                """, DivergenciaSeparacao.class).setParameter("pedido", pedido).getSingleResultOrNull();
    }

    void exigirSemDivergencia(Pedido pedido) {
        if (pendente(pedido) != null) throw new ConflictException("O pedido aguarda decisão do supervisor.");
    }

    void exigirCompleta(Pedido pedido, EtapaSaida etapa) {
        var quantidades = leituras.quantidades(pedido.id, etapa);
        var previsto = previstos(pedido);
        if (previsto.isEmpty() || previsto.values().stream()
                .anyMatch(item -> quantidades.getOrDefault(item.produto.id, 0L) != item.quantidade)) {
            throw new ConflictException("Confira todas as quantidades no coletor antes de concluir.");
        }
    }

    void descartarLeituras(Long pedidoId) {
        leituras.delete("pedido.id", pedidoId);
    }

    void limparExpedicao(Long pedidoId) {
        leituras.delete("pedido.id = ?1 and etapa = ?2", pedidoId, EtapaSaida.EXPEDICAO);
    }

    private Alvo alvo(EtapaSaida etapa, Long id, boolean bloquear) {
        if (etapa == EtapaSaida.SEPARACAO) {
            Pedido pedido = bloquear ? pedidos.findById(id, LockModeType.PESSIMISTIC_WRITE) : pedidos.findById(id);
            if (pedido == null) throw new EntityNotFoundException("Pedido não encontrado.");
            exigirAberto(pedido);
            if (pedido.separadoEm != null) throw new ConflictException("A separação deste pedido já foi concluída.");
            return new Alvo(pedido, null);
        }
        Expedicao expedicao = bloquear ? expedicoes.findById(id, LockModeType.PESSIMISTIC_WRITE) : expedicoes.findById(id);
        if (expedicao == null) throw new EntityNotFoundException("Expedição não encontrada.");
        Pedido pedido = expedicao.pedido;
        if (bloquear) pedidos.bloquearAtualizado(pedido);
        exigirAberto(pedido);
        if (expedicao.status != StatusExpedicao.PENDENTE || pedido.separadoEm == null) {
            throw new ConflictException("Selecione uma expedição pendente com separação concluída.");
        }
        return new Alvo(pedido, expedicao);
    }

    boolean separacaoDisponivel(Pedido pedido) {
        return pedido.separadoEm == null && PEDIDOS_ABERTOS.contains(pedido.status) && usarColetor(pedido);
    }

    private void exigirAberto(Pedido pedido) {
        if (!PEDIDOS_ABERTOS.contains(pedido.status)) {
            throw new ConflictException("O pedido não está disponível para conferência.");
        }
        if (!usarColetor(pedido)) throw new ConflictException("Este pedido usa o fluxo de balcão.");
    }

    private ColetorSaidaResponse montarResposta(EtapaSaida etapa, Alvo alvo) {
        if (etapa == EtapaSaida.EXPEDICAO && checkout.obrigatorio(alvo.pedido)) {
            return new ColetorSaidaResponse(documento(alvo.pedido, alvo.expedicao), List.of(), null,
                    checkout.resposta(alvo.pedido));
        }
        var quantidades = leituras.quantidades(alvo.pedido.id, etapa);
        List<Item> itens = previstos(alvo.pedido).values().stream().map(item -> {
            Produto produto = item.produto;
            return new Item(produto.id, produto.codigo, produto.nome, produto.unidadeMedida.sigla,
                    item.quantidade, quantidades.getOrDefault(produto.id, 0L),
                    produto.embalagens.stream().map(ProdutoEmbalagemResponse::from).toList(),
                    etapa == EtapaSaida.SEPARACAO && enderecamento != null
                            ? enderecamento.sugestoes(alvo.pedido.id, produto.id) : List.of(),
                    etapa == EtapaSaida.SEPARACAO && produto.controlaLote
                            ? lotes.separar(alvo.pedido.id, produto.id) : List.of());
        }).toList();
        var divergencia = etapa == EtapaSaida.SEPARACAO ? pendente(alvo.pedido) : null;
        return new ColetorSaidaResponse(documento(alvo.pedido, alvo.expedicao), itens,
                divergencia == null ? null : divergencia.motivo, null);
    }

    private Documento documento(Pedido pedido, Expedicao expedicao) {
        return new Documento(expedicao == null ? pedido.id : expedicao.id, pedido.numero, pedido.cliente,
                expedicao == null ? null : expedicao.transportadora, checkout.obrigatorio(pedido)
                        ? mini.system.wms.entity.enums.FluxoSaida.CHECKOUT_VOLUMES : estrategias.fluxoSaidaDoPedido(pedido));
    }

    private Map<Long, Previsto> previstos(Pedido pedido) {
        var produtos = new LinkedHashMap<Long, Previsto>();
        for (var linha : pedido.itens) {
            if (linha.quantidade == 0) continue;
            var previsto = new Previsto(linha.produto, linha.quantidade);
            produtos.merge(linha.produto.id, previsto, (anterior, atual) ->
                    new Previsto(anterior.produto, anterior.quantidade + atual.quantidade));
        }
        return produtos;
    }

    private record Alvo(Pedido pedido, Expedicao expedicao) {}
    private record Previsto(Produto produto, long quantidade) {}
}
