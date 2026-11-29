package mini.system.wms.api.dto.estrategia;

import mini.system.wms.entity.EstrategiaExpedicao;

/**
 * DTO da estratégia da área EXPEDICAO (usado em GET e PUT). Nesta fase carrega
 * apenas {@code observacoes} (sem flag de modo de estoque — MEDIUM-2/§2.6).
 */
public record EstrategiaExpedicaoDto(String observacoes) {

    public static EstrategiaExpedicaoDto from(EstrategiaExpedicao entity) {
        return new EstrategiaExpedicaoDto(entity.observacoes);
    }
}
