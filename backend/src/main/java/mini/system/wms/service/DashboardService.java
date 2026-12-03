package mini.system.wms.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;

import mini.system.wms.exception.BusinessException;
import mini.system.wms.repository.PedidoRepository;
import mini.system.wms.security.ArmazemAutenticado;
import mini.system.wms.util.HorarioOperacional;

@ApplicationScoped
public class DashboardService {
    public enum GrupoPedido {
        ABERTOS("aberto"), RESERVADOS("reservado"), ATRASADOS("atrasado"),
        SEPARACAO("em_separacao"), CONFERENCIA("em_conferencia"), CONFERIDOS("conferido"), EXPEDIDOS("expedido");

        private final String coluna;

        GrupoPedido(String coluna) {
            this.coluna = coluna;
        }
    }

    public record Tracking(long abertos, long reservados, long atrasados, long separacao, long conferencia,
            long conferidos, long expedidos, int prazoDias) {}
    public record PedidoDetalhe(Long id, String numero, String cliente, String status, String statusOperacional,
            LocalDate data, LocalDateTime criadoEm, LocalDate prazo, long processadas, long previstas, Long expedicaoId) {}
    public record PaginaPedidos(List<PedidoDetalhe> pedidos, boolean temMais) {}
    public record Estoque(long produtos, long unidades, long reservadas, long abaixoMinimo, BigDecimal valor,
            long semCusto, long inventariados, long semDivergencia) {}
    public record Desempenho(String etapa, Long usuarioId, String usuario, boolean noRanking, long documentos,
            long unidades, long volumes, Double tempoMedioSegundos, Double tempoTotalSegundos, long temposMedidos) {}

    private static final int TAMANHO_PAGINA = 25;

    // O isolamento por unidade das tabelas operacionais é aplicado pelo interceptor do recurso.
    private static final String TRACKING = """
            with fatos as (
                select p.id, p.numero, p.cliente, p.status, p.data, p.criado_em,
                       p.data + cast(:prazo as integer) as prazo, p.separado_em, p.checkout_em,
                       (%s) as aguarda_expedicao,
                       (%s) as fluxo,
                       coalesce(itens.previstas, 0) as previstas,
                       coalesce(leituras.separadas, 0) as separadas,
                       coalesce(leituras.conferidas, 0) as conferidas,
                       coalesce(volumes.embaladas, 0) as embaladas
                from pedido p
                left join lateral (select sum(i.quantidade) as previstas from pedido_item i
                    where i.pedido_id = p.id) itens on true
                left join lateral (
                    select sum(l.quantidade) filter (where l.etapa = 'SEPARACAO') as separadas,
                           sum(l.quantidade) filter (where l.etapa = 'EXPEDICAO') as conferidas
                    from leitura_saida l where l.pedido_id = p.id
                ) leituras on true
                left join lateral (
                    select count(v.id) > 0 as tem_volumes, sum(i.quantidade) as embaladas from volume_checkout v
                    left join volume_checkout_item i on i.volume_id = v.id where v.pedido_id = p.id
                ) volumes on true
                where p.status <> 'CANCELADO'
            ), fases as (
                select *, (%s) as preparo from fatos
            ), conferencia as (
                select *, aguarda_expedicao and (preparo = 'CONFERIDO' or (preparo = 'CONFERENCIA_ITEM'
                    and previstas > 0 and conferidas >= previstas)) as conferido,
                    status = 'EXPEDIDO' as expedido
                from fases
            ), grupos as (
                select *, aguarda_expedicao and not conferido as aberto,
                    status = 'RESERVADO' and not conferido as reservado,
                    aguarda_expedicao and prazo < :hoje as atrasado,
                    aguarda_expedicao and preparo = 'SEPARACAO' as em_separacao,
                    aguarda_expedicao and not conferido and preparo in ('CHECKOUT', 'CONFERENCIA_ITEM') as em_conferencia
                from conferencia
            )
            """.formatted(PedidoRepository.SQL_PEDIDO_ABERTO, SaidaPedidoSql.FLUXO.formatted("volumes.tem_volumes"),
                    SaidaPedidoSql.ETAPA_PREPARO);

    private final EntityManager em;
    private final EstrategiaService estrategias;
    private final ArmazemAutenticado autenticado;

    public DashboardService(EntityManager em, EstrategiaService estrategias, ArmazemAutenticado autenticado) {
        this.em = em;
        this.estrategias = estrategias;
        this.autenticado = autenticado;
    }

    public Tracking tracking() {
        int prazo = estrategias.getPedido().prazoExpedicaoDashboard;
        Object[] row = (Object[]) consultaTracking("""
                select count(*) filter (where aberto), count(*) filter (where reservado),
                    count(*) filter (where atrasado), count(*) filter (where em_separacao),
                    count(*) filter (where em_conferencia), count(*) filter (where conferido),
                    count(*) filter (where expedido)
                from grupos
                """, prazo).getSingleResult();
        return new Tracking(inteiro(row[0]), inteiro(row[1]), inteiro(row[2]), inteiro(row[3]),
                inteiro(row[4]), inteiro(row[5]), inteiro(row[6]), prazo);
    }

    @SuppressWarnings("unchecked")
    public PaginaPedidos pedidos(GrupoPedido grupo, int pagina) {
        if (grupo == null || pagina < 0 || pagina > Integer.MAX_VALUE / TAMANHO_PAGINA) {
            throw new BusinessException("Grupo de pedidos ou página inválida.");
        }
        int prazo = estrategias.getPedido().prazoExpedicaoDashboard;
        List<Object[]> linhas = consultaTracking("""
                select id, numero, cliente, status, case when conferido then 'CONFERIDO' else status end,
                    data, criado_em, prazo,
                    case when conferido then previstas when em_separacao then separadas
                        when fluxo = 'CONFERENCIA_ITEM' then conferidas else embaladas end,
                    previstas, case when conferido then (
                        select e.id from expedicao e where e.pedido_id = grupos.id and e.status = 'PENDENTE'
                    ) end
                from grupos where %s order by data desc, id desc
                """.formatted(grupo.coluna), prazo)
                .setFirstResult(pagina * TAMANHO_PAGINA).setMaxResults(TAMANHO_PAGINA + 1).getResultList();

        var pedidos = linhas.stream().limit(TAMANHO_PAGINA).map(linha -> new PedidoDetalhe(
                inteiro(linha[0]), (String) linha[1], (String) linha[2], (String) linha[3], (String) linha[4],
                data(linha[5]), dataHora(linha[6]), data(linha[7]), inteiro(linha[8]), inteiro(linha[9]),
                linha[10] == null ? null : inteiro(linha[10]))).toList();
        return new PaginaPedidos(pedidos, linhas.size() > TAMANHO_PAGINA);
    }

    private Query consultaTracking(String selecao, int prazo) {
        return em.createNativeQuery(TRACKING + selecao).setParameter("prazo", prazo)
                .setParameter("hoje", HorarioOperacional.hoje())
                .setParameter("fluxoPadrao", estrategias.fluxoSaida(null).name());
    }

    public Estoque estoque() {
        Object[] totais = (Object[]) em.createNativeQuery("""
                select count(*), coalesce(sum(saldofisico), 0), coalesce(sum(saldoreservado), 0),
                    count(*) filter (where ativo and saldofisico - saldoreservado < estoqueminimo),
                    coalesce(sum(saldofisico * custo_medio_unitario), 0),
                    count(*) filter (where saldofisico > 0 and custo_medio_unitario is null)
                from produto
                """).getSingleResult();
        Object[] contagens = (Object[]) em.createNativeQuery("""
                select count(*), count(*) filter (where saldoanterior = quantidadecontada)
                from (
                    select distinct on (produto_id) saldoanterior, quantidadecontada
                    from inventario
                    where aprovadoem is not null and canceladoem is null and endereco_id is null
                    order by produto_id, contadoem desc, id desc
                ) ultimas
                """).getSingleResult();
        return new Estoque(inteiro(totais[0]), inteiro(totais[1]), inteiro(totais[2]), inteiro(totais[3]),
                (BigDecimal) totais[4], inteiro(totais[5]), inteiro(contagens[0]), inteiro(contagens[1]));
    }

    @SuppressWarnings("unchecked")
    public List<Desempenho> operacional(LocalDate inicio, LocalDate fim) {
        if (inicio == null || fim == null || fim.isBefore(inicio)) {
            throw new BusinessException("Informe um período válido.");
        }
        List<Object[]> linhas = em.createNativeQuery("""
                with atividades as (
                    select 'SEPARACAO' as etapa, p.separado_por_id as usuario_id,
                        p.separado_em as fim, leitura.inicio, itens.unidades, 0 as volumes
                    from pedido p
                    cross join lateral (select sum(i.quantidade) as unidades from pedido_item i
                        where i.pedido_id = p.id) itens
                    cross join lateral (select min(l.lido_em) as inicio from leitura_saida l
                        where l.pedido_id = p.id and l.etapa = 'SEPARACAO') leitura
                    where p.separado_em >= :inicio and p.separado_em < :fim and p.status <> 'CANCELADO'

                    union all
                    select 'CONFERENCIA', p.checkout_por_id, p.checkout_em, volumes.inicio, itens.unidades, 0
                    from pedido p
                    cross join lateral (select sum(i.quantidade) as unidades from pedido_item i
                        where i.pedido_id = p.id) itens
                    cross join lateral (select min(v.criado_em) as inicio from volume_checkout v
                        where v.pedido_id = p.id) volumes
                    where p.checkout_em >= :inicio and p.checkout_em < :fim and p.status <> 'CANCELADO'

                    union all
                    select 'CONFERENCIA', e.expedido_por_id, e.expedido_em, leitura.inicio, leitura.unidades, 0
                    from expedicao e join pedido p on p.id = e.pedido_id
                    cross join lateral (select min(l.lido_em) as inicio, sum(l.quantidade) as unidades
                        from leitura_saida l where l.pedido_id = p.id and l.etapa = 'EXPEDICAO') leitura
                    where e.expedido_em >= :inicio and e.expedido_em < :fim and e.status = 'EXPEDIDO'
                        and p.checkout_em is null and coalesce(p.fluxo_saida, :fluxoPadrao) = 'CONFERENCIA_ITEM'
                        and leitura.unidades is not null

                    union all
                    select 'RECEBIMENTO', r.confirmado_por_id, r.confirmado_em, leitura.inicio, itens.unidades, 0
                    from recebimento r
                    cross join lateral (select sum(coalesce(i.quantidade_recebida, i.quantidade)) as unidades
                        from recebimento_item i where i.recebimento_id = r.id) itens
                    cross join lateral (select min(l.lido_em) as inicio from leitura_recebimento l
                        where l.recebimento_id = r.id) leitura
                    where r.confirmado_em >= :inicio and r.confirmado_em < :fim and r.status = 'CONFIRMADO'

                    union all
                    select 'EXPEDICAO', e.expedido_por_id, e.expedido_em, null, itens.unidades, volumes.total
                    from expedicao e
                    cross join lateral (select sum(i.quantidade) as unidades from pedido_item i
                        where i.pedido_id = e.pedido_id) itens
                    cross join lateral (select count(*) as total from volume_checkout v
                        where v.pedido_id = e.pedido_id and v.lido_em is not null) volumes
                    where e.expedido_em >= :inicio and e.expedido_em < :fim and e.status = 'EXPEDIDO'
                ), medidas as (
                    select *, case when fim >= inicio then extract(epoch from fim - inicio) end as segundos
                    from atividades
                )
                select etapa, u.id, u.nome, case etapa
                        when 'SEPARACAO' then coalesce(u.funcao_separador, false)
                        when 'CONFERENCIA' then coalesce(u.funcao_conferente, false)
                        else false end,
                    count(*), coalesce(sum(unidades), 0), sum(volumes), avg(segundos), sum(segundos), count(segundos)
                from medidas m left join usuario u on u.id = m.usuario_id and u.armazem_id = :unidade
                group by etapa, u.id, u.nome, u.funcao_separador, u.funcao_conferente
                order by etapa, count(*) desc, sum(unidades) desc nulls last, u.nome, u.id
                """).setParameter("inicio", inicio.atStartOfDay()).setParameter("fim", fim.plusDays(1).atStartOfDay())
                .setParameter("unidade", autenticado.exigirUsuario().armazem.id)
                .setParameter("fluxoPadrao", estrategias.fluxoSaida(null).name()).getResultList();
        return linhas.stream().map(linha -> new Desempenho((String) linha[0],
                linha[1] == null ? null : inteiro(linha[1]), (String) linha[2], (Boolean) linha[3],
                inteiro(linha[4]), inteiro(linha[5]), inteiro(linha[6]), decimal(linha[7]), decimal(linha[8]),
                inteiro(linha[9]))).toList();
    }

    private static long inteiro(Object valor) {
        return ((Number) valor).longValue();
    }

    private static Double decimal(Object valor) {
        return valor == null ? null : ((Number) valor).doubleValue();
    }

    private static LocalDate data(Object valor) {
        return valor instanceof java.sql.Date data ? data.toLocalDate() : (LocalDate) valor;
    }

    private static LocalDateTime dataHora(Object valor) {
        return valor instanceof java.sql.Timestamp timestamp ? timestamp.toLocalDateTime() : (LocalDateTime) valor;
    }
}