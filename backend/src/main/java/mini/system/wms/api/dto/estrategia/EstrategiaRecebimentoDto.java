package mini.system.wms.api.dto.estrategia;

import mini.system.wms.entity.EstrategiaRecebimento;

/**
 * DTO da estratégia da área RECEBIMENTO (usado em GET e PUT).
 */
public record EstrategiaRecebimentoDto(boolean autoConfirmar, Boolean coletorAtivo) {

    public static EstrategiaRecebimentoDto from(EstrategiaRecebimento entity, boolean ehArmazem) {
        return new EstrategiaRecebimentoDto(entity.autoConfirmar, ehArmazem || entity.coletorAtivo);
    }
}
