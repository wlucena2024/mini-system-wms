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
        BigDecimal valorUnitario,
        BigDecimal valorEstoque,
        boolean ativo,
        String ean13,
        List<ProdutoEmbalagemResponse> embalagens) {

    public static ProdutoResponse from(Produto entity) {
        BigDecimal valor = entity.valorUnitario != null ? entity.valorUnitario : BigDecimal.ZERO;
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
                valor,
                valor.multiply(BigDecimal.valueOf(entity.saldoFisico)),
                entity.ativo,
                entity.ean13Base(),
                entity.embalagens.stream().map(ProdutoEmbalagemResponse::from).toList());
    }
}
