package mini.system.wms.service;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.LockModeType;
import jakarta.transaction.Transactional;
import mini.system.wms.api.dto.cadastroProduto.ProdutoEmbalagemResponse;
import mini.system.wms.api.dto.expedicao.ColetorSaidaResponse;
import mini.system.wms.api.dto.expedicao.ColetorSaidaResponse.Documento;
import mini.system.wms.api.dto.expedicao.ColetorSaidaResponse.Item;
import mini.system.wms.entity.Expedicao;
import mini.system.wms.entity.LeituraSaida;
import mini.system.wms.entity.Pedido;
import mini.system.wms.entity.Produto;
import mini.system.wms.entity.enums.EtapaSaida;
import mini.system.wms.entity.enums.StatusExpedicao;
import mini.system.wms.entity.enums.StatusPedido;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.repository.ExpedicaoRepository;
import mini.system.wms.repository.LeituraSaidaRepository;
import mini.system.wms.repository.PedidoRepository;

@ApplicationScoped
public class ColetorSaidaService {
    private static final List<StatusPedido> PEDIDOS_ABERTOS = List.of(StatusPedido.RESERVADO, StatusPedido.BAIXADO);

    private final PedidoRepository pedidos;
    private final ExpedicaoRepository expedicoes;
    private final LeituraSaidaRepository leituras;

    public ColetorSaidaService(PedidoRepository pedidos, ExpedicaoRepository expedicoes, LeituraSaidaRepository leituras) {
        this.pedidos = pedidos;
        this.expedicoes = expedicoes;
        this.leituras = leituras;
    }

    public List<Documento> listar(EtapaSaida etapa) {
        if (etapa == EtapaSaida.SEPARACAO) {
            return pedidos.list("separadoEm is null and status in ?1 order by id desc", PEDIDOS_ABERTOS)
                    .stream().map(pedido -> documento(pedido, null)).toList();
        }
        return expedicoes.list("status = ?1 and pedido.separadoEm is not null and pedido.status in ?2 order by id desc",
                StatusExpedicao.PENDENTE, PEDIDOS_ABERTOS).stream()
                .map(expedicao -> documento(expedicao.pedido, expedicao)).toList();
    }

    public ColetorSaidaResponse detalhes(EtapaSaida etapa, Long id) {
        return montarResposta(etapa, alvo(etapa, id, false));
    }

    @Transactional
    public ColetorSaidaResponse ler(EtapaSaida etapa, Long id, String codigo) {
        Alvo alvo = alvo(etapa, id, true);
        var embalagem = alvo.pedido.itens.stream()
                .flatMap(item -> item.produto.embalagens.stream())
                .filter(item -> codigo.equals(item.ean13)).findFirst()
                .orElseThrow(() -> new BusinessException("Este código de barras não pertence aos produtos do pedido."));
        long conferido = leituras.quantidades(alvo.pedido.id, etapa).getOrDefault(embalagem.produto.id, 0L);
        long previsto = previstos(alvo.pedido).get(embalagem.produto.id).quantidade;
        if (embalagem.fatorConversao > previsto - conferido) {
            throw new ConflictException("Esta leitura soma " + embalagem.fatorConversao + " "
                    + embalagem.produto.unidadeMedida.sigla + ", mas faltam apenas " + (previsto - conferido) + " no pedido.");
        }
        LeituraSaida leitura = new LeituraSaida();
        leitura.pedido = alvo.pedido;
        leitura.produto = embalagem.produto;
        leitura.etapa = etapa;
        leitura.quantidade = embalagem.fatorConversao;
        leituras.persist(leitura);
        return montarResposta(etapa, alvo);
    }

    @Transactional
    public ColetorSaidaResponse desfazer(EtapaSaida etapa, Long id, Long produtoId) {
        Alvo alvo = alvo(etapa, id, true);
        LeituraSaida ultima = leituras.find("pedido.id = ?1 and etapa = ?2 and produto.id = ?3 order by id desc",
                alvo.pedido.id, etapa, produtoId).firstResultOptional()
                .orElseThrow(() -> new ConflictException("Este produto não tem uma leitura nesta etapa para desfazer."));
        leituras.delete(ultima);
        return montarResposta(etapa, alvo);
    }

    @Transactional
    public void concluirSeparacao(Long pedidoId) {
        Pedido pedido = alvo(EtapaSaida.SEPARACAO, pedidoId, true).pedido;
        exigirCompleta(pedido, EtapaSaida.SEPARACAO);
        pedido.separadoEm = LocalDateTime.now();
    }

    void exigirCompleta(Pedido pedido, EtapaSaida etapa) {
        var quantidades = leituras.quantidades(pedido.id, etapa);
        var previsto = previstos(pedido);
        if (previsto.isEmpty() || previsto.values().stream()
                .anyMatch(item -> quantidades.getOrDefault(item.produto.id, 0L) != item.quantidade)) {
            throw new ConflictException("Confira todas as quantidades no coletor antes de concluir.");
        }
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
        if (bloquear) pedidos.getEntityManager().refresh(pedido, LockModeType.PESSIMISTIC_WRITE);
        exigirAberto(pedido);
        if (expedicao.status != StatusExpedicao.PENDENTE || pedido.separadoEm == null) {
            throw new ConflictException("Selecione uma expedição pendente com separação concluída.");
        }
        return new Alvo(pedido, expedicao);
    }

    private void exigirAberto(Pedido pedido) {
        if (!PEDIDOS_ABERTOS.contains(pedido.status)) {
            throw new ConflictException("O pedido não está disponível para conferência.");
        }
    }

    private ColetorSaidaResponse montarResposta(EtapaSaida etapa, Alvo alvo) {
        var quantidades = leituras.quantidades(alvo.pedido.id, etapa);
        List<Item> itens = previstos(alvo.pedido).values().stream().map(item -> {
            Produto produto = item.produto;
            return new Item(produto.id, produto.codigo, produto.nome, produto.unidadeMedida.sigla,
                    item.quantidade, quantidades.getOrDefault(produto.id, 0L),
                    produto.embalagens.stream().map(ProdutoEmbalagemResponse::from).toList());
        }).toList();
        return new ColetorSaidaResponse(documento(alvo.pedido, alvo.expedicao), itens);
    }

    private Documento documento(Pedido pedido, Expedicao expedicao) {
        return new Documento(expedicao == null ? pedido.id : expedicao.id, pedido.numero, pedido.cliente,
                expedicao == null ? null : expedicao.transportadora);
    }

    private Map<Long, Previsto> previstos(Pedido pedido) {
        var produtos = new LinkedHashMap<Long, Previsto>();
        for (var linha : pedido.itens) {
            var previsto = new Previsto(linha.produto, linha.quantidade);
            produtos.merge(linha.produto.id, previsto, (anterior, atual) ->
                    new Previsto(anterior.produto, anterior.quantidade + atual.quantidade));
        }
        return produtos;
    }

    private record Alvo(Pedido pedido, Expedicao expedicao) {}
    private record Previsto(Produto produto, long quantidade) {}
}
