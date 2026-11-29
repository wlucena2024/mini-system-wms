package mini.system.wms.api.dto.estrategia;

import mini.system.wms.entity.EstrategiaExpedicao;

/**
 * DTO da estratégia da área EXPEDICAO (usado em GET e PUT).
 */
public record EstrategiaExpedicaoDto(String observacoes, Boolean coletoresAtivos) {

    public static EstrategiaExpedicaoDto from(EstrategiaExpedicao entity, boolean ehArmazem) {
        return new EstrategiaExpedicaoDto(entity.observacoes, ehArmazem || entity.coletoresAtivos);
    }
}
