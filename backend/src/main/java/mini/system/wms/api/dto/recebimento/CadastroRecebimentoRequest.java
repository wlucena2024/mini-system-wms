package mini.system.wms.api.dto.recebimento;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * Payload de criação de recebimento, com seus itens.
 */
public record CadastroRecebimentoRequest(
        String fornecedor,
        LocalDate data,
        @NotEmpty @Valid List<ItemRequest> itens) {

    /**
     * Item do recebimento: produto, quantidade e valor unitário da nota. Se o
     * valor não for informado, usa o valor unitário atual do produto.
     */
    public record ItemRequest(
            @NotNull Long produtoId,
            @Positive int quantidade,
            @PositiveOrZero @Digits(integer = 12, fraction = 2) BigDecimal valorUnitario) {
    }
}
