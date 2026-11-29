package mini.system.wms.api.dto.estrategia;

import jakarta.validation.constraints.PositiveOrZero;

import mini.system.wms.entity.EstrategiaEstoque;

/**
 * DTO da estratégia da área ESTOQUE (usado em GET e PUT).
 */
public record EstrategiaEstoqueDto(
        @PositiveOrZero int estoqueMinimoPadrao,
        boolean alertaBaixoEstoqueAtivo) {

    public static EstrategiaEstoqueDto from(EstrategiaEstoque entity) {
        return new EstrategiaEstoqueDto(entity.estoqueMinimoPadrao, entity.alertaBaixoEstoqueAtivo);
    }
}
