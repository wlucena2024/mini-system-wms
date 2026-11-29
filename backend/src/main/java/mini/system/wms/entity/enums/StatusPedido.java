package mini.system.wms.entity.enums;

/**
 * Status de um pedido. Não existe ABERTO: um pedido já aplica seu efeito de
 * estoque na criação (RESERVADO em modo RESERVA, BAIXADO em modo BAIXA_DIRETA).
 */
public enum StatusPedido {
    RESERVADO,
    BAIXADO,
    EXPEDIDO,
    CANCELADO
}
