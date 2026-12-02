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
import jakarta.validation.constraints.Size;

/**
 * Payload de criação de recebimento, com seus itens.
 */
public record CadastroRecebimentoRequest(
        String fornecedor,
        LocalDate data,
        @NotEmpty List<@NotNull @Valid ItemRequest> itens,
        @Size(max = 60) String notaFiscal, @Positive Long fornecedorId, @Positive Long previsaoId) {

    public CadastroRecebimentoRequest(String fornecedor, LocalDate data, List<ItemRequest> itens, String notaFiscal, Long fornecedorId) {
        this(fornecedor, data, itens, notaFiscal, fornecedorId, null);
    }

    public CadastroRecebimentoRequest(String fornecedor, LocalDate data, List<ItemRequest> itens, String notaFiscal) {
        this(fornecedor, data, itens, notaFiscal, null);
    }

    /**
     * A quantidade e o custo da nota são expressos na unidade base do produto.
     */
    public record ItemRequest(
            @NotNull Long produtoId,
            @Positive int quantidade,
            @com.fasterxml.jackson.annotation.JsonAlias("valorUnitario")
            @PositiveOrZero @Digits(integer = 12, fraction = 6) BigDecimal custoUnitario,
            @Size(max = 60) String codigoLote, LocalDate validade) {
        public ItemRequest(Long produtoId, int quantidade, BigDecimal custoUnitario) {
            this(produtoId, quantidade, custoUnitario, null, null);
        }
    }
}
