package mini.system.wms.api.dto.cadastroProduto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.math.BigDecimal;

/**
 * Payload de criação/atualização de produto. {@code estoqueMinimo} é um
 * {@link Integer} nullable (NIT-2): quando ausente, o serviço aplica o
 * {@code estoqueMinimoPadrao} da estratégia de estoque. Os saldos nunca são
 * aceitos pelo CRUD (AC-3).
 */
public record CadastroProdutoRequest(
        @NotBlank String codigo,
        @NotBlank String nome,
        String descricao,
        @NotNull Long unidadeMedidaId,
        @PositiveOrZero Integer estoqueMinimo,
        @PositiveOrZero @Digits( integer = 12, fraction = 2) BigDecimal valorUnitario,
        String ean13) {
}
