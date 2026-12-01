package mini.system.wms.api.dto.estrategia;

import mini.system.wms.entity.EstrategiaExpedicao;

/**
 * DTO da estratégia da área EXPEDICAO (usado em GET e PUT).
 */
public record EstrategiaExpedicaoDto(String observacoes, Boolean coletoresAtivos, Boolean checkoutAtivo,
        mini.system.wms.entity.enums.FluxoSaida fluxoSaida) {

    public static EstrategiaExpedicaoDto from(EstrategiaExpedicao entity, boolean ehArmazem) {
        return new EstrategiaExpedicaoDto(entity.observacoes, ehArmazem || entity.coletoresAtivos,
                ehArmazem || entity.checkoutAtivo,
                ehArmazem || entity.checkoutAtivo ? mini.system.wms.entity.enums.FluxoSaida.CHECKOUT_VOLUMES
                        : entity.coletoresAtivos ? mini.system.wms.entity.enums.FluxoSaida.CONFERENCIA_ITEM
                                : mini.system.wms.entity.enums.FluxoSaida.BALCAO);
    }
}
