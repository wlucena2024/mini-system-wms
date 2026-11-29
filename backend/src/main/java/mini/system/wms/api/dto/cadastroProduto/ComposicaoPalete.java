package mini.system.wms.api.dto.cadastroProduto;

import java.math.BigDecimal;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import mini.system.wms.entity.ProdutoEmbalagem;

public record ComposicaoPalete(
        @NotNull Long unidadeComponenteId,
        @NotNull @Positive Integer lastro,
        @NotNull @Positive Integer camadas,
        @Positive @Digits(integer = 6, fraction = 2) BigDecimal alturaCm) {

    public static ComposicaoPalete from(ProdutoEmbalagem embalagem) {
        if (embalagem.unidadeComponenteId == null) return null;
        return new ComposicaoPalete(embalagem.unidadeComponenteId, embalagem.lastro,
                embalagem.camadas, embalagem.alturaCm == null ? null : embalagem.alturaCm.stripTrailingZeros());
    }
}
