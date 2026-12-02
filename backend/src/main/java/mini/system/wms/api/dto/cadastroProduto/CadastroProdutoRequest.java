package mini.system.wms.api.dto.cadastroProduto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Positive;
import jakarta.validation.Valid;

import java.math.BigDecimal;
import java.util.List;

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
        @com.fasterxml.jackson.annotation.JsonAlias("valorUnitario")
        @PositiveOrZero @Digits(integer = 12, fraction = 2) BigDecimal precoVenda,
        String ean13,
        List<@NotNull @Valid EmbalagemRequest> embalagens,
        Boolean controlaLote) {

    public CadastroProdutoRequest(String codigo, String nome, String descricao, Long unidadeMedidaId,
            Integer estoqueMinimo, BigDecimal precoVenda, String ean13, List<EmbalagemRequest> embalagens) {
        this(codigo, nome, descricao, unidadeMedidaId, estoqueMinimo, precoVenda, ean13, embalagens, null);
    }

    public record EmbalagemRequest(
            @NotNull Long unidadeMedidaId, @NotBlank String ean13,
            @Positive Integer fatorConversao, @Valid ComposicaoPalete palete, Boolean codigoInterno) {}
}
