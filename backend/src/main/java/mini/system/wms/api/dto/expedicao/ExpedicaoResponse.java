package mini.system.wms.api.dto.expedicao;

import java.time.LocalDate;

import mini.system.wms.entity.Expedicao;
import mini.system.wms.entity.enums.StatusExpedicao;

/**
 * Representação de resposta de uma expedição.
 */
public record ExpedicaoResponse(
        Long id,
        Long pedidoId,
        String pedidoNumero,
        LocalDate data,
        StatusExpedicao status,
        String transportadora,
        String observacao,
        boolean pedidoSeparado,
        boolean checkoutConcluido) {

    public static ExpedicaoResponse from(Expedicao entity) {
        Long pedidoId = entity.pedido != null ? entity.pedido.id : null;
        String pedidoNumero = entity.pedido != null ? entity.pedido.numero : null;
        return new ExpedicaoResponse(
                entity.id,
                pedidoId,
                pedidoNumero,
                entity.data,
                entity.status,
                entity.transportadora,
                entity.observacao,
                entity.pedido != null && entity.pedido.separadoEm != null,
                entity.pedido != null && entity.pedido.checkoutEm != null);
    }
}
