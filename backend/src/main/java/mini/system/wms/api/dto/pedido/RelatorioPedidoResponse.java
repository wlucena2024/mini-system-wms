package mini.system.wms.api.dto.pedido;

import java.time.LocalDate;

/**
 * Relatório de balanço de pedidos físicos vs. virtuais em um período. Conta
 * apenas pedidos efetivos (status RESERVADO, BAIXADO, EXPEDIDO); CANCELADO é
 * excluído (FR-11/AC-12).
 */
public record RelatorioPedidoResponse(
        long qtdFisico,
        long totalUnidadesFisico,
        long qtdVirtual,
        long totalUnidadesVirtual,
        LocalDate inicio,
        LocalDate fim) {
}
