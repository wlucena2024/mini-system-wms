package mini.system.wms.entity.enums;

/**
 * Tipo de movimentação no livro-razão de estoque (append-only).
 */
public enum TipoMovimentacao {
    ENTRADA,
    SAIDA,
    RESERVA,
    LIBERACAO_RESERVA,
    ESTORNO_RECEBIMENTO,
    ESTORNO_EXPEDICAO
}
