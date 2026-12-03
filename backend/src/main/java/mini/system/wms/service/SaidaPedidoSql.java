package mini.system.wms.service;

final class SaidaPedidoSql {

    // A consulta pode reaproveitar a agregação dos volumes ou consultar apenas sua existência.
    static final String FLUXO = """
            case when p.checkout_em is not null or (%s) then 'CHECKOUT_VOLUMES'
                else coalesce(p.fluxo_saida, :fluxoPadrao) end
            """;

    static final String ETAPA_PREPARO = """
            case
                when fluxo = 'BALCAO' then 'BALCAO'
                when separado_em is null then 'SEPARACAO'
                when fluxo = 'CONFERENCIA_ITEM' then 'CONFERENCIA_ITEM'
                when checkout_em is null then 'CHECKOUT'
                else 'CONFERIDO'
            end
            """;

    private SaidaPedidoSql() {}
}
