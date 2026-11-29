package mini.system.wms.api.dto.alerta;

import java.time.LocalDateTime;

import mini.system.wms.entity.AlertaEstoque;

/**
 * Representação de resposta de um alerta de estoque.
 */
public record AlertaResponse(
        Long id,
        Long produtoId,
        String produtoCodigo,
        String produtoNome,
        int saldoNoMomento,
        int estoqueMinimo,
        LocalDateTime dataHora,
        boolean lido) {

    public static AlertaResponse from(AlertaEstoque entity) {
        Long produtoId = entity.produto != null ? entity.produto.id : null;
        String produtoCodigo = entity.produto != null ? entity.produto.codigo : null;
        String produtoNome = entity.produto != null ? entity.produto.nome : null;
        return new AlertaResponse(
                entity.id,
                produtoId,
                produtoCodigo,
                produtoNome,
                entity.saldoNoMomento,
                entity.estoqueMinimo,
                entity.dataHora,
                entity.lido);
    }
}
