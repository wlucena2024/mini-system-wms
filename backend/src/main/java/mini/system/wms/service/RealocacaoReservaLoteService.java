package mini.system.wms.service;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import mini.system.wms.api.dto.PaginaConsulta;
import mini.system.wms.entity.Pedido;
import mini.system.wms.entity.PedidoItem;
import mini.system.wms.entity.Usuario;
import mini.system.wms.entity.enums.FluxoSaida;
import mini.system.wms.entity.enums.OrigemDocumento;
import mini.system.wms.entity.enums.PermissaoTela;
import mini.system.wms.entity.enums.StatusPedido;
import mini.system.wms.exception.AcessoNegadoException;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.repository.ExpedicaoRepository;
import mini.system.wms.repository.PedidoRepository;
import mini.system.wms.security.ArmazemAutenticado;
import mini.system.wms.service.LoteEstoqueService.DestinoReserva;
import mini.system.wms.util.HorarioOperacional;

@ApplicationScoped
public class RealocacaoReservaLoteService {
    public record Previa(int quantidadeOrigem, long disponivel, int minimo, boolean podeReduzir,
            boolean temPreparo, String versaoPreparo) {}
    public record Solicitar(@NotNull @Positive Integer quantidadeOrigem, @NotNull @PositiveOrZero Integer quantidadeRealocada,
            @NotBlank @Size(max = 32) String versaoPreparo, boolean devolucaoConfirmada,
            @NotBlank @Size(max = 160) String motivo) {}
    public record Registro(long id, long loteOrigemId, String loteOrigem, long pedidoId, String numero,
            int quantidadeOrigem, int quantidadeRealocada, List<DestinoReserva> destinos, boolean reiniciouPreparo,
            String motivo, String operador, LocalDateTime ocorridoEm) {}

    private record Preparo(boolean iniciado, String versao) {}
    private record Alvo(Pedido pedido, RastreabilidadeLoteService.Lote origem, int quantidade, int minimo,
            boolean podeReduzir, Preparo preparo) {}

    private final EntityManager em;
    private final PedidoRepository pedidos;
    private final ExpedicaoRepository expedicoes;
    private final RastreabilidadeLoteService rastreabilidade;
    private final LoteEstoqueService lotes;
    private final MovimentacaoEstoqueService estoque;
    private final CheckoutService checkout;
    private final ColetorSaidaService coletor;
    private final ArmazemAutenticado autenticado;
    private final ObjectMapper json;

    public RealocacaoReservaLoteService(EntityManager em, PedidoRepository pedidos, ExpedicaoRepository expedicoes,
            RastreabilidadeLoteService rastreabilidade, LoteEstoqueService lotes, MovimentacaoEstoqueService estoque,
            CheckoutService checkout, ColetorSaidaService coletor, ArmazemAutenticado autenticado, ObjectMapper json) {
        this.em = em;
        this.pedidos = pedidos;
        this.expedicoes = expedicoes;
        this.rastreabilidade = rastreabilidade;
        this.lotes = lotes;
        this.estoque = estoque;
        this.checkout = checkout;
        this.coletor = coletor;
        this.autenticado = autenticado;
        this.json = json;
    }

    public Previa previa(long lote, long pedidoId) {
        supervisor();
        var pedido = buscarPedido(pedidoId, LockModeType.NONE);
        var alvo = validar(pedido, rastreabilidade.consultarLote(lote));
        return new Previa(alvo.quantidade(), lotes.quantidadeDisponivel(alvo.origem().produtoId()), alvo.minimo(),
                alvo.podeReduzir(), alvo.preparo().iniciado(), alvo.preparo().versao());
    }

    public Registro realocar(long lote, long pedidoId, Solicitar dados) {
        var usuario = supervisor();
        var pedido = buscarPedido(pedidoId, LockModeType.PESSIMISTIC_WRITE);
        estoque.lockProdutos(List.of(rastreabilidade.consultarLote(lote).produtoId()));
        var alvo = validar(pedido, rastreabilidade.consultarLote(lote));

        if (alvo.quantidade() != dados.quantidadeOrigem() || !alvo.preparo().versao().equals(dados.versaoPreparo())) {
            throw new ConflictException("A reserva ou o preparo mudou. Atualize a prévia antes de confirmar.");
        }
        if (alvo.preparo().iniciado() && !dados.devolucaoConfirmada()) {
            throw new ConflictException("Confirme a devolução física dos itens separados e o desmonte dos volumes antes de continuar.");
        }
        int realocada = dados.quantidadeRealocada();
        if (realocada > alvo.quantidade()) {
            throw new BusinessException("Informe uma quantidade igual ou menor que as unidades reservadas neste lote.");
        }
        if (realocada < alvo.minimo()) {
            throw new ConflictException(alvo.podeReduzir() ? "O pedido ficaria sem itens. Use o cancelamento do pedido."
                    : "O pedido possui faturamento ou confirmação do ERP. Mantenha a quantidade original.");
        }

        var destinos = lotes.realocar(pedido.id, alvo.origem().produtoId(), lote, realocada);
        String motivo = dados.motivo().strip();
        int reducao = alvo.quantidade() - realocada;
        if (reducao > 0) {
            estoque.liberarReserva(alvo.origem().produtoId(), reducao, OrigemDocumento.PEDIDO, pedido.id, pedido.numero,
                    "Ajuste após realocação do lote " + alvo.origem().codigo() + " | " + motivo, UUID.randomUUID());
            reduzirItens(pedido, alvo.origem().produtoId(), reducao);
        }
        if (alvo.preparo().iniciado()) reiniciar(pedido);

        var agora = HorarioOperacional.agora();
        long id = numero(em.createNativeQuery("""
                insert into realocacao_reserva_lote (lote_origem_id,pedido_id,quantidade_origem,quantidade_realocada,
                    destinos,reiniciou_preparo,motivo,operador,ocorrido_em)
                values (:lote,:pedido,:origem,:realocada,cast(:destinos as jsonb),:reiniciou,:motivo,:operador,:agora)
                returning id
                """).setParameter("lote", lote).setParameter("pedido", pedido.id).setParameter("origem", alvo.quantidade())
                .setParameter("realocada", realocada).setParameter("destinos", serializar(destinos))
                .setParameter("reiniciou", alvo.preparo().iniciado()).setParameter("motivo", motivo)
                .setParameter("operador", usuario.login).setParameter("agora", agora).getSingleResult());
        return new Registro(id, lote, alvo.origem().codigo(), pedido.id, pedido.numero, alvo.quantidade(), realocada,
                destinos, alvo.preparo().iniciado(), motivo, usuario.login, agora);
    }

    @SuppressWarnings("unchecked")
    public PaginaConsulta<Registro> historico(long lote, int pagina) {
        rastreabilidade.consultarLote(lote);
        if (pagina < 0 || pagina > (Integer.MAX_VALUE - 51) / 50) throw new BusinessException("Página inválida.");
        List<Object[]> rows = em.createNativeQuery("""
                select r.id,r.lote_origem_id,l.codigo,r.pedido_id,p.numero,r.quantidade_origem,r.quantidade_realocada,
                    cast(r.destinos as text),r.reiniciou_preparo,r.motivo,r.operador,r.ocorrido_em
                from realocacao_reserva_lote r join lote_estoque l on l.id = r.lote_origem_id
                join pedido p on p.id = r.pedido_id
                where r.lote_origem_id = :lote
                   or r.destinos @> jsonb_build_array(jsonb_build_object('loteId', cast(:lote as bigint)))
                order by r.id desc
                """).setParameter("lote", lote).setFirstResult(pagina * 50).setMaxResults(51).getResultList();
        return new PaginaConsulta<>(rows.stream().limit(50).map(r -> new Registro(numero(r[0]), numero(r[1]),
                (String) r[2], numero(r[3]), (String) r[4], ((Number) r[5]).intValue(), ((Number) r[6]).intValue(),
                lerDestinos((String) r[7]), (boolean) r[8], (String) r[9], (String) r[10],
                r[11] instanceof java.sql.Timestamp ts ? ts.toLocalDateTime() : (LocalDateTime) r[11])).toList(),
                rows.size() > 50);
    }

    private Alvo validar(Pedido pedido, RastreabilidadeLoteService.Lote lote) {
        if (pedido.status != StatusPedido.RESERVADO) throw new ConflictException("O pedido precisa ter reserva ativa.");
        if (lote.bloqueadoEm() == null && !lote.validade().isBefore(HorarioOperacional.hoje())) {
            throw new ConflictException("Esta realocação é reservada a lotes bloqueados ou vencidos.");
        }
        coletor.exigirSemDivergencia(pedido);
        int quantidade = lotes.quantidadeReservada(pedido.id, lote.id());
        long referenteAoProduto = pedido.itens.stream().filter(i -> i.produto.id.equals(lote.produtoId()))
                .mapToLong(i -> i.quantidade).sum();
        if (quantidade <= 0 || quantidade > referenteAoProduto) {
            throw new ConflictException("O pedido não tem uma reserva válida neste lote.");
        }
        boolean podeReduzir = pedido.confirmadoIntegracaoEm == null
                && expedicoes.findByPedidoId(pedido.id).filter(e -> e.faturadoEm != null).isEmpty();
        long total = pedido.itens.stream().mapToLong(i -> i.quantidade).sum();
        int minimo = podeReduzir ? (total == quantidade ? 1 : 0) : quantidade;
        return new Alvo(pedido, lote, quantidade, minimo, podeReduzir, preparo(pedido.id));
    }

    private Preparo preparo(long pedido) {
        var r = (Object[]) em.createNativeQuery("""
                with leituras as (
                    select jsonb_agg(id order by id) dados from leitura_saida where pedido_id = :pedido
                ), volumes as (
                    select jsonb_agg(jsonb_build_array(id,caixa_fechada,lido_em) order by id) dados
                    from volume_checkout where pedido_id = :pedido
                ), itens as (
                    select jsonb_agg(jsonb_build_array(i.volume_id,i.produto_id,i.quantidade)
                        order by i.volume_id,i.produto_id) dados
                    from volume_checkout_item i join volume_checkout v on v.id = i.volume_id where v.pedido_id = :pedido
                )
                select p.separado_em is not null or p.checkout_em is not null or l.dados is not null or v.dados is not null,
                    md5(cast(jsonb_build_array(p.separado_em,p.checkout_em,l.dados,v.dados,i.dados) as text))
                from pedido p cross join leituras l cross join volumes v cross join itens i where p.id = :pedido
                """).setParameter("pedido", pedido).getSingleResult();
        return new Preparo((boolean) r[0], (String) r[1]);
    }

    private void reiniciar(Pedido pedido) {
        if (pedido.fluxoSaida == null || pedido.fluxoSaida == FluxoSaida.BALCAO) {
            pedido.fluxoSaida = checkout.obrigatorio(pedido) ? FluxoSaida.CHECKOUT_VOLUMES : FluxoSaida.CONFERENCIA_ITEM;
        }
        checkout.descartarVolumes(pedido);
        coletor.descartarLeituras(pedido.id);
        pedido.separadoEm = null;
        pedido.separadoPorId = null;
        pedido.checkoutEm = null;
        pedido.checkoutPorId = null;
    }

    private static void reduzirItens(Pedido pedido, long produto, int reducao) {
        int restante = reducao;
        var itens = pedido.itens.stream().filter(i -> i.produto.id.equals(produto))
                .sorted(Comparator.comparing((PedidoItem i) -> i.id).reversed()).toList();
        for (var item : itens) {
            int retirar = Math.min(restante, item.quantidade);
            if (retirar == 0) continue;
            if (item.quantidadeSolicitada == null) item.quantidadeSolicitada = item.quantidade;
            item.quantidade -= retirar;
            restante -= retirar;
            if (restante == 0) return;
        }
        throw new IllegalStateException("A quantidade a reduzir excede os itens do pedido.");
    }

    private Pedido buscarPedido(long id, LockModeType lock) {
        var pedido = pedidos.findById(id, lock);
        if (pedido == null) throw new EntityNotFoundException("Pedido não encontrado nesta unidade.");
        return pedido;
    }

    private Usuario supervisor() {
        var usuario = autenticado.exigirUsuario();
        if (!autenticado.ehSupervisor() || !PermissaoTela.PEDIDOS.permite(usuario)) {
            throw new AcessoNegadoException("A realocação exige um supervisor com acesso aos pedidos.");
        }
        return usuario;
    }

    private String serializar(List<DestinoReserva> destinos) {
        try {
            return json.writeValueAsString(destinos);
        } catch (JsonProcessingException falha) {
            throw new IllegalStateException("Não foi possível registrar os lotes de destino.", falha);
        }
    }

    private List<DestinoReserva> lerDestinos(String destinos) {
        try {
            return json.readValue(destinos, new TypeReference<List<DestinoReserva>>() {});
        } catch (JsonProcessingException falha) {
            throw new IllegalStateException("Não foi possível ler a realocação registrada.", falha);
        }
    }

    private static long numero(Object valor) {
        return ((Number) valor).longValue();
    }
}
