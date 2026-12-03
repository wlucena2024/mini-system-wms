package mini.system.wms.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import mini.system.wms.api.dto.expedicao.CheckoutResponse;
import mini.system.wms.api.dto.expedicao.ColetorSaidaResponse.Documento;
import mini.system.wms.entity.Pedido;
import mini.system.wms.entity.Produto;
import mini.system.wms.entity.ProdutoEmbalagem;
import mini.system.wms.entity.VolumeCheckout;
import mini.system.wms.entity.enums.StatusPedido;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.repository.ExpedicaoRepository;
import mini.system.wms.util.HorarioOperacional;

@ApplicationScoped
public class CheckoutService {
    @jakarta.inject.Inject FilaOperacionalService fila;
    @jakarta.inject.Inject LoteEstoqueService lotes;
    @jakarta.inject.Inject MovimentacaoEstoqueService estoque;
    @jakarta.inject.Inject
    mini.system.wms.security.ArmazemAutenticado autenticado;

    private static final List<StatusPedido> ABERTOS = List.of(StatusPedido.RESERVADO, StatusPedido.BAIXADO);

    private final EntityManager em;
    private final EstrategiaService estrategias;
    private final ExpedicaoRepository expedicoes;

    public CheckoutService(EntityManager em, EstrategiaService estrategias, ExpedicaoRepository expedicoes) {
        this.em = em;
        this.estrategias = estrategias;
        this.expedicoes = expedicoes;
    }

    public boolean disponivel() {
        return estrategias.checkoutAtivo() || !em.createQuery("""
                select p.id from Pedido p where p.status in :status
                    and (p.fluxoSaida = 'CHECKOUT_VOLUMES'
                        or exists (select v.id from VolumeCheckout v where v.pedido = p))
                """, Long.class).setParameter("status", ABERTOS).setMaxResults(1).getResultList().isEmpty();
    }

    public boolean obrigatorio(Pedido pedido) {
        return estrategias.fluxoSaidaDoPedido(pedido) == mini.system.wms.entity.enums.FluxoSaida.CHECKOUT_VOLUMES
                || pedido.checkoutEm != null || !em.createQuery("""
                select v.id from VolumeCheckout v where v.pedido.id = :id
                """, Long.class).setParameter("id", pedido.id).setMaxResults(1).getResultList().isEmpty();
    }

    public List<Documento> listar() {
        return em.createQuery("""
                select p from Pedido p where p.separadoEm is not null and p.status in :status
                    and (p.fluxoSaida = 'CHECKOUT_VOLUMES' or (p.fluxoSaida is null and :ativo = true)
                        or exists (select v.id from VolumeCheckout v where v.pedido = p))
                order by p.id desc
                """, Pedido.class).setParameter("status", ABERTOS)
                .setParameter("ativo", estrategias.checkoutAtivo()).getResultList().stream()
                .map(p -> new Documento(p.id, p.numero, p.cliente, null)).toList();
    }

    public CheckoutResponse consultar(Long pedidoId) {
        return resposta(pedido(pedidoId, false));
    }

    public CheckoutResponse criarVolume(Long pedidoId) {
        Pedido pedido = editavel(pedidoId);
        registrarVolume(pedido, false);
        return resposta(pedido);
    }

    private VolumeCheckout registrarVolume(Pedido pedido, boolean caixaFechada) {
        var volume = new VolumeCheckout();
        volume.pedido = pedido;
        volume.caixaFechada = caixaFechada;
        volume.criadoEm = HorarioOperacional.agora();
        em.persist(volume);
        return volume;
    }

    public CheckoutResponse embalar(Long pedidoId, Long volumeId, String codigo, int embalagens) {
        Pedido pedido = editavel(pedidoId);
        VolumeCheckout volume = volume(pedido, volumeId);
        exigirVolumeAberto(volume);
        var embalagem = embalagem(pedido, codigo);
        int quantidade = quantidadeDisponivel(pedido, embalagem, embalagens);
        volume.itens.merge(embalagem.produto.id, quantidade, Math::addExact);
        return resposta(pedido);
    }

    public enum ModoLeitura { AUTOMATICO, CAIXA_FECHADA, TRANSFERIR }

    public CheckoutResponse lerProduto(Long pedidoId, Long volumeId, String codigo, int embalagens, ModoLeitura modo) {
        Pedido pedido = editavel(pedidoId);
        var embalagem = embalagem(pedido, codigo);
        Long produtoId = embalagem.produto.id;
        boolean unidadeBase = embalagem.unidadeMedida.id.equals(embalagem.produto.unidadeMedida.id);
        if (modo == ModoLeitura.AUTOMATICO && unidadeBase) {
            int quantidade = quantidadeDisponivel(pedido, embalagem, embalagens);
            var destino = volumeId == null ? null : volume(pedido, volumeId);
            if (destino == null || destino.caixaFechada) {
                destino = volumes(pedido).stream().filter(v -> !v.caixaFechada).findFirst()
                        .orElseGet(() -> registrarVolume(pedido, false));
            }
            destino.itens.merge(produtoId, quantidade, Math::addExact);
            return resposta(pedido);
        }
        if (embalagens < 1 || embalagens > 100) {
            throw new BusinessException("Informe até 100 caixas físicas por leitura.");
        }
        if (modo == ModoLeitura.TRANSFERIR) {
            if (unidadeBase || volumeId == null) {
                throw new BusinessException("Selecione o volume de origem e leia o GTIN da caixa fechada.");
            }
            var origem = volume(pedido, volumeId);
            exigirVolumeAberto(origem);
            int atual = origem.itens.getOrDefault(produtoId, 0);
            long quantidade = (long) embalagem.fatorConversao * embalagens;
            if (quantidade <= 0 || quantidade > atual) {
                throw new ConflictException("O volume de origem não tem unidades suficientes deste produto.");
            }
            int restante = atual - (int) quantidade;
            if (restante == 0) origem.itens.remove(produtoId);
            else origem.itens.put(produtoId, restante);
        } else {
            quantidadeDisponivel(pedido, embalagem, embalagens);
        }
        for (int i = 0; i < embalagens; i++) {
            registrarVolume(pedido, true).itens.put(produtoId, embalagem.fatorConversao);
        }
        return resposta(pedido);
    }

    private static ProdutoEmbalagem embalagem(Pedido pedido, String codigo) {
        return pedido.itens.stream().filter(item -> item.quantidade > 0)
                .flatMap(item -> item.produto.embalagens.stream())
                .filter(item -> codigo.equals(item.ean13)).findFirst()
                .orElseThrow(() -> new BusinessException("Este código de barras não pertence a um produto do pedido."));
    }

    private int quantidadeDisponivel(Pedido pedido, ProdutoEmbalagem embalagem, int embalagens) {
        long quantidade = (long) embalagem.fatorConversao * embalagens;
        Long produtoId = embalagem.produto.id;
        long disponivel = previstos(pedido).get(produtoId).quantidade() - embalados(volumes(pedido)).getOrDefault(produtoId, 0L);
        if (quantidade <= 0 || quantidade > disponivel) {
            throw new ConflictException("Restam " + disponivel + " " + embalagem.produto.unidadeMedida.sigla
                    + " deste produto para embalar.");
        }
        return Math.toIntExact(quantidade);
    }

    public CheckoutResponse retirarProduto(Long pedidoId, Long volumeId, Long produtoId) {
        Pedido pedido = editavel(pedidoId);
        var volume = volume(pedido, volumeId);
        exigirVolumeAberto(volume);
        volume.itens.remove(produtoId);
        return resposta(pedido);
    }

    public CheckoutResponse excluirVolume(Long pedidoId, Long volumeId) {
        Pedido pedido = editavel(pedidoId);
        em.remove(volume(pedido, volumeId));
        return resposta(pedido);
    }

    public CheckoutResponse concluir(Long pedidoId) {
        Pedido pedido = pedido(pedidoId, true);
        if (pedido.checkoutEm != null) {
            garantirExpedicao(pedido);
            return resposta(pedido);
        }
        if (lotes != null) {
            estoque.lockProdutos(pedido.itens.stream().filter(i -> i.produto.controlaLote)
                    .map(i -> i.produto.id).toList());
            lotes.exigirPedidoSemBloqueio(pedido.id);
        }
        var volumes = volumes(pedido);
        var quantidades = embalados(volumes);
        if (volumes.isEmpty() || volumes.stream().anyMatch(v -> v.itens.isEmpty())
                || previstos(pedido).entrySet().stream().anyMatch(e ->
                        quantidades.getOrDefault(e.getKey(), 0L) != e.getValue().quantidade())) {
            throw new ConflictException("Distribua todas as unidades do pedido e retire os volumes vazios.");
        }
        pedido.checkoutEm = HorarioOperacional.agora();
        pedido.checkoutPorId = autenticado.usuarioIdOuNulo();
        garantirExpedicao(pedido);
        return resposta(pedido);
    }

    private void garantirExpedicao(Pedido pedido) {
        if (expedicoes.findByPedidoId(pedido.id).isEmpty()) {
            expedicoes.criarPendente(pedido, null, null);
        }
    }

    private static void exigirVolumeAberto(VolumeCheckout volume) {
        if (volume.caixaFechada) throw new ConflictException("Para corrigir uma caixa fechada, exclua o volume inteiro.");
    }

    public CheckoutResponse reabrir(Long pedidoId) {
        Pedido pedido = pedido(pedidoId, true, !autenticado.ehSupervisor());
        pedido.checkoutEm = null;
        pedido.checkoutPorId = null;
        limparLeituras(pedido);
        return resposta(pedido);
    }

    public void lerVolume(Pedido pedido, String codigo, String operador) {
        if (pedido.checkoutEm == null) throw new ConflictException("Conclua o checkout antes de ler os volumes.");
        var volume = volumes(pedido).stream().filter(v -> v.codigo().equals(codigo)).findFirst()
                .orElseThrow(() -> new BusinessException("Este código não identifica um volume deste pedido."));
        if (volume.lidoEm == null) {
            volume.lidoEm = HorarioOperacional.agora();
            volume.lidoPor = operador;
        }
    }

    void descartarVolumes(Pedido pedido) {
        volumes(pedido).forEach(em::remove);
    }

    public void limparLeituras(Pedido pedido) {
        for (var volume : volumes(pedido)) {
            volume.lidoEm = null;
            volume.lidoPor = null;
        }
    }

    public void exigirConferencia(Pedido pedido) {
        if (pedido.checkoutEm == null) throw new ConflictException("Conclua o checkout antes de expedir.");
        var volumes = volumes(pedido);
        if (volumes.isEmpty() || volumes.stream().anyMatch(volume -> volume.lidoEm == null)) {
            throw new ConflictException("Leia todos os volumes do pedido antes de expedir.");
        }
    }

    public CheckoutResponse resposta(Pedido pedido) {
        var volumes = volumes(pedido);
        var quantidades = embalados(volumes);
        var produtos = previstos(pedido).values().stream().map(item -> {
            var produto = item.produto();
            return new CheckoutResponse.Produto(produto.id, produto.codigo, produto.nome, produto.unidadeMedida.sigla,
                    item.quantidade(), quantidades.getOrDefault(produto.id, 0L));
        }).toList();
        var dadosVolumes = volumes.stream().map(volume -> new CheckoutResponse.Volume(volume.id, volume.codigo(), volume.caixaFechada,
                volume.lidoEm, volume.lidoPor, volume.itens.entrySet().stream().sorted(Map.Entry.comparingByKey())
                        .map(item -> new CheckoutResponse.Item(item.getKey(), item.getValue())).toList())).toList();
        Long expedicaoId = pedido.checkoutEm == null ? null : expedicoes.findByPedidoId(pedido.id)
                .filter(expedicao -> expedicao.status == mini.system.wms.entity.enums.StatusExpedicao.PENDENTE)
                .map(expedicao -> expedicao.id).orElse(null);
        return new CheckoutResponse(pedido.id, pedido.numero, pedido.checkoutEm, expedicaoId, produtos, dadosVolumes);
    }

    private Pedido pedido(Long id, boolean bloquear) {
        return pedido(id, bloquear, true);
    }

    private Pedido pedido(Long id, boolean bloquear, boolean exigirAtribuicao) {
        Pedido pedido = bloquear ? em.find(Pedido.class, id, LockModeType.PESSIMISTIC_WRITE) : em.find(Pedido.class, id);
        if (pedido == null) throw new EntityNotFoundException("Pedido não encontrado.");
        if (!ABERTOS.contains(pedido.status) || pedido.separadoEm == null) {
            throw new ConflictException("O checkout exige um pedido em aberto com separação concluída.");
        }
        if (!obrigatorio(pedido)) throw new ConflictException("Ative o checkout nas estratégias da unidade.");
        if (bloquear && exigirAtribuicao && fila != null) {
            fila.exigirResponsavel(pedido.id, FilaOperacionalService.Etapa.CONFERENCIA);
        }
        return pedido;
    }

    private Pedido editavel(Long pedidoId) {
        Pedido pedido = pedido(pedidoId, true);
        if (pedido.checkoutEm != null) throw new ConflictException("Reabra o checkout para editar os volumes.");
        return pedido;
    }

    private VolumeCheckout volume(Pedido pedido, Long id) {
        return volumes(pedido).stream().filter(v -> v.id.equals(id)).findFirst()
                .orElseThrow(() -> new EntityNotFoundException("Volume não encontrado neste pedido."));
    }

    private List<VolumeCheckout> volumes(Pedido pedido) {
        return em.createQuery("""
                select distinct v from VolumeCheckout v left join fetch v.itens where v.pedido.id = :id order by v.id
                """, VolumeCheckout.class).setParameter("id", pedido.id).getResultList();
    }

    private static Map<Long, Long> embalados(List<VolumeCheckout> volumes) {
        Map<Long, Long> totais = new LinkedHashMap<>();
        volumes.forEach(volume -> volume.itens.forEach((id, quantidade) -> totais.merge(id, quantidade.longValue(), Long::sum)));
        return totais;
    }

    private static Map<Long, Previsto> previstos(Pedido pedido) {
        Map<Long, Previsto> produtos = new LinkedHashMap<>();
        pedido.itens.stream().filter(item -> item.quantidade > 0).forEach(item ->
                produtos.merge(item.produto.id, new Previsto(item.produto, item.quantidade),
                        (anterior, atual) -> new Previsto(anterior.produto(), anterior.quantidade() + atual.quantidade())));
        return produtos;
    }

    private record Previsto(Produto produto, long quantidade) {}
}
