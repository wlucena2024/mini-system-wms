package mini.system.wms.api.dto.estrategia;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import mini.system.wms.entity.EstrategiaPedido;
import mini.system.wms.entity.enums.ModoBaixa;

/**
 * DTO da estratégia da área PEDIDO (usado em GET e PUT).
 *
 * <p>{@code diasSemanaDashboard} é opcional no PUT (null = mantém o valor atual),
 * o que preserva a compatibilidade com clientes antigos. Quando informado, deve
 * estar entre 1 e 7.</p>
 */
public record EstrategiaPedidoDto(
        @NotNull ModoBaixa modoBaixa,
        @NotBlank String prefixoFisico,
        @NotBlank String prefixoVirtual,
        @Positive int numeroInicialFisico,
        @Positive int numeroInicialVirtual,
        @Positive int incremento,
        boolean numeracaoAutomaticaAtiva,
        @Min(value = 1, message = "Informe um valor entre 1 e 7.")
        @Max(value = 7, message = "Informe um valor entre 1 e 7.")
        Integer diasSemanaDashboard,
        @Min(1) @Max(365) Integer prazoExpedicaoDashboard) {

    public static EstrategiaPedidoDto from(EstrategiaPedido entity) {
        return new EstrategiaPedidoDto(
                entity.modoBaixa,
                entity.prefixoFisico,
                entity.prefixoVirtual,
                entity.numeroInicialFisico,
                entity.numeroInicialVirtual,
                entity.incremento,
                entity.numeracaoAutomaticaAtiva,
                entity.diasSemanaDashboard, entity.prazoExpedicaoDashboard);
    }
}
