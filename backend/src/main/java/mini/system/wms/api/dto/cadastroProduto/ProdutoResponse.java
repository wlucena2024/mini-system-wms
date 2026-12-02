package mini.system.wms.api.dto.cadastroProduto;

import mini.system.wms.entity.Produto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Representação de resposta de um produto. {@code saldoDisponivel} é calculado
 * ({@code saldoFisico - saldoReservado}); os saldos não são campos editáveis
 * (AC-3).
 */
public record ProdutoResponse(
        Long id,
        String codigo,
        String nome,
        String descricao,
        Long unidadeMedidaId,
        String unidadeSigla,
        int estoqueMinimo,
        int saldoFisico,
        int saldoReservado,
        int saldoDisponivel,
        BigDecimal precoVenda,
        BigDecimal custoMedioUnitario,
        BigDecimal valorEstoque,
        boolean ativo,
        boolean controlaLote,
        String ean13,
        List<ProdutoEmbalagemResponse> embalagens) {

    public static ProdutoResponse from(Produto entity) {
        BigDecimal valorEstoque = entity.saldoFisico == 0 ? BigDecimal.ZERO : entity.custoMedioUnitario == null
                ? null : entity.custoMedioUnitario.multiply(BigDecimal.valueOf(entity.saldoFisico))
                        .setScale(2, java.math.RoundingMode.HALF_UP);
        Long unidadeId = entity.unidadeMedida != null ? entity.unidadeMedida.id : null;
        String unidadeSigla = entity.unidadeMedida != null ? entity.unidadeMedida.sigla : null;
        return new ProdutoResponse(
                entity.id,
                entity.codigo,
                entity.nome,
                entity.descricao,
                unidadeId,
                unidadeSigla,
                entity.estoqueMinimo,
                entity.saldoFisico,
                entity.saldoReservado,
                entity.saldoFisico - entity.saldoReservado,
                entity.precoVenda,
                entity.custoMedioUnitario,
                valorEstoque,
                entity.ativo,
                entity.controlaLote,
                entity.ean13Base(),
                entity.embalagens.stream().map(ProdutoEmbalagemResponse::from).toList());
    }

    @com.fasterxml.jackson.annotation.JsonProperty("valorUnitario")
    public BigDecimal valorUnitario() { return precoVenda; }
}
