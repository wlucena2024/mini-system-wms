package mini.system.wms.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.orm.panache.PanacheRepository;
import mini.system.wms.entity.Pedido;
import mini.system.wms.entity.enums.TipoPedido;

/**
 * Repositório de pedidos.
 */
@ApplicationScoped
public class PedidoRepository implements PanacheRepository<Pedido> {
    public static final String SQL_PEDIDO_ABERTO = """
            p.status = 'RESERVADO' or (p.status = 'BAIXADO' and p.canal_operacional is distinct from 'BALCAO')
            """.strip();

    public Pedido bloquearAtualizado(Pedido pedido) {
        var em = getEntityManager();
        em.flush();
        em.refresh(pedido, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        return pedido;
    }

    /**
     * Projeção do relatório físico-vs-virtual: tipo do pedido, quantidade de
     * pedidos e soma das unidades dos itens no período.
     */
    public record TipoBalanco(TipoPedido tipo, long qtdPedidos, long totalUnidades) {
    }

    /**
     * Valor vendido (soma de quantidade x valor unitário) por tipo de pedido.
     */
    public record TipoValor(TipoPedido tipo, BigDecimal valor) {
    }

    /**
     * Indica se já existe um pedido com o número informado (número é único).
     */
    public boolean existsByNumero(String numero) {
        return count("numero", numero) > 0;
    }

    /**
     * Maior sufixo numérico já usado para um dado prefixo de numeração.
     * Interpreta a parte após o prefixo como inteiro; retorna 0 quando ainda
     * não há pedidos com esse prefixo (o gerador parte do valor inicial da
     * estratégia nesse caso). O {@code length(prefixo) + 1} é 1-based no SQL.
     */
    public int maxNumeroForPrefix(String prefixo) {
        Integer max = getEntityManager()
                .createQuery(
                        "select max(cast(substring(p.numero, :inicio) as integer)) "
                                + "from Pedido p where p.numero like :padrao",
                        Integer.class)
                .setParameter("inicio", prefixo.length() + 1)
                .setParameter("padrao", prefixo + "%")
                .getSingleResult();
        return max == null ? 0 : max;
    }

    /**
     * Relatório por tipo no período [inicio, fim], contando apenas pedidos
     * efetivos — status em {RESERVADO, BAIXADO, EXPEDIDO}. Pedidos CANCELADO
     * são excluídos (FR-11/AC-12). Retorna, por tipo, a contagem de pedidos e a
     * soma das unidades dos itens.
     */
    public List<TipoBalanco> countByTipoAndPeriodo(LocalDate inicio, LocalDate fim) {
        return getEntityManager()
                .createQuery(
                        "select new mini.system.wms.repository.PedidoRepository$TipoBalanco("
                                + "p.tipo, count(distinct p.id), coalesce(sum(i.quantidade), 0)) "
                                + "from Pedido p left join p.itens i "
                                + "where p.data between :inicio and :fim "
                                + "and p.status in (mini.system.wms.entity.enums.StatusPedido.RESERVADO, "
                                + "mini.system.wms.entity.enums.StatusPedido.BAIXADO, "
                                + "mini.system.wms.entity.enums.StatusPedido.EXPEDIDO) "
                                + "group by p.tipo",
                        TipoBalanco.class)
                .setParameter("inicio", inicio)
                .setParameter("fim", fim)
                .getResultList();
    }

    /**
     * Valor vendido por tipo no período [inicio, fim], contando apenas pedidos
     * efetivos (RESERVADO, BAIXADO, EXPEDIDO), a mesma regra do relatório de
     * quantidades. Usa o valor unitário fotografado em cada item do pedido.
     */
    public List<TipoValor> somarValorPorTipo(LocalDate inicio, LocalDate fim) {
        List<Object[]> linhas = getEntityManager()
                .createQuery(
                        "select p.tipo, sum(i.quantidade * i.valorUnitario) "
                                + "from Pedido p join p.itens i "
                                + "where p.data between :inicio and :fim "
                                + "and p.status in (mini.system.wms.entity.enums.StatusPedido.RESERVADO, "
                                + "mini.system.wms.entity.enums.StatusPedido.BAIXADO, "
                                + "mini.system.wms.entity.enums.StatusPedido.EXPEDIDO) "
                                + "group by p.tipo",
                        Object[].class)
                .setParameter("inicio", inicio)
                .setParameter("fim", fim)
                .getResultList();
        List<TipoValor> resultado = new ArrayList<>();
        for (Object[] linha : linhas) {
            BigDecimal valor = linha[1] == null ? BigDecimal.ZERO : new BigDecimal(linha[1].toString());
            resultado.add(new TipoValor((TipoPedido) linha[0], valor));
        }
        return resultado;
    }
}
