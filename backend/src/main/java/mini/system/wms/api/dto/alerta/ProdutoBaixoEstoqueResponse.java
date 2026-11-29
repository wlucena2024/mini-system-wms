package mini.system.wms.api.dto.alerta;

import mini.system.wms.entity.Produto;

/**
 * Representação de um produto atualmente em estoque baixo (saldo disponível no
 * limite ou abaixo do estoque mínimo), independente do histórico de alertas.
 */
public record ProdutoBaixoEstoqueResponse(
        Long produtoId,
        String codigo,
        String nome,
        int saldoFisico,
        int saldoReservado,
        int saldoDisponivel,
        int estoqueMinimo) {

    public static ProdutoBaixoEstoqueResponse from(Produto entity) {
        return new ProdutoBaixoEstoqueResponse(
                entity.id,
                entity.codigo,
                entity.nome,
                entity.saldoFisico,
                entity.saldoReservado,
                entity.saldoFisico - entity.saldoReservado,
                entity.estoqueMinimo);
    }
}
