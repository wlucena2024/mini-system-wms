package mini.system.wms.entity.enums;

/**
 * Documento de origem de uma movimentação de estoque.
 * AJUSTE é reservado para ajustes manuais (fora de escopo nesta fase).
 */
public enum OrigemDocumento {
    RECEBIMENTO,
    PEDIDO,
    EXPEDICAO,
    AJUSTE,
    DEVOLUCAO,
    AVARIA,
    TRANSFERENCIA
}
