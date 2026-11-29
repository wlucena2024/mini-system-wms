package mini.system.wms.api.dto.estrategia;

import mini.system.wms.entity.EstrategiaRecebimento;

/**
 * DTO da estratégia da área RECEBIMENTO (usado em GET e PUT).
 */
public record EstrategiaRecebimentoDto(boolean autoConfirmar) {

    public static EstrategiaRecebimentoDto from(EstrategiaRecebimento entity) {
        return new EstrategiaRecebimentoDto(entity.autoConfirmar);
    }
}
