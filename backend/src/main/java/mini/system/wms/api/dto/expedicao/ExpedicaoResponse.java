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
        Long transportadoraId,
        String observacao,
        boolean pedidoSeparado,
        boolean checkoutConcluido, mini.system.wms.entity.enums.FluxoSaida fluxoSaida, Faturamento faturamento) {

    public record Faturamento(String numero, String serie, String chaveAcesso, java.time.Instant registradoEm) {}

    public static ExpedicaoResponse from(Expedicao entity) {
        Long pedidoId = entity.pedido != null ? entity.pedido.id : null;
        String pedidoNumero = entity.pedido != null ? entity.pedido.numero : null;
        return new ExpedicaoResponse(
                entity.id,
                pedidoId,
                pedidoNumero,
                entity.data,
                entity.status,
                entity.transportadora, entity.transportadoraId,
                entity.observacao,
                entity.pedido != null && entity.pedido.separadoEm != null,
                entity.pedido != null && entity.pedido.checkoutEm != null,
                entity.pedido == null ? null : entity.pedido.fluxoSaida,
                entity.faturadoEm == null ? null : new Faturamento(
                        entity.nfeNumero, entity.nfeSerie, entity.nfeChave, entity.faturadoEm));
    }
}
