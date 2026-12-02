package mini.system.wms.api.dto.pedido;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import mini.system.wms.entity.Pedido;
import mini.system.wms.entity.enums.ModoBaixa;
import mini.system.wms.entity.enums.StatusPedido;
import mini.system.wms.entity.enums.TipoPedido;

/**
 * Representação de resposta de um pedido, com seus itens.
 */
public record PedidoResponse(
        Long id,
        String numero,
        TipoPedido tipo,
        String plataforma,
        String numeroExterno,
        String cliente,
        Long clienteId,
        LocalDate data,
        StatusPedido status,
        String statusOperacional,
        mini.system.wms.entity.enums.CanalPedido canalOperacional,
        java.time.Instant confirmadoIntegracaoEm,
        ModoBaixa modoBaixa,
        BigDecimal valorTotal,
        List<ItemResponse> itens) {

    /**
     * Item do pedido na resposta.
     */
    public record ItemResponse(
            Long id,
            Long produtoId,
            String produtoCodigo,
            int quantidade,
            Integer quantidadeSolicitada,
            BigDecimal valorUnitario,
            BigDecimal valorTotal) {
    }

    public static PedidoResponse from(Pedido entity) {
        List<ItemResponse> itens = entity.itens.stream()
                .map(item -> {
                    BigDecimal valor = item.valorUnitario != null ? item.valorUnitario : BigDecimal.ZERO;
                    return new ItemResponse(
                            item.id,
                            item.produto != null ? item.produto.id : null,
                            item.produto != null ? item.produto.codigo : null,
                            item.quantidade,
                            item.quantidadeSolicitada,
                            valor,
                            valor.multiply(BigDecimal.valueOf(item.quantidade)));
                })
                .toList();
        BigDecimal total = itens.stream()
                .map(ItemResponse::valorTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new PedidoResponse(
                entity.id,
                entity.numero,
                entity.tipo,
                entity.plataforma,
                entity.numeroExterno,
                entity.cliente, entity.clienteId,
                entity.data,
                entity.status,
                statusOperacional(entity),
                entity.canalOperacional,
                entity.confirmadoIntegracaoEm,
                entity.modoBaixa,
                total,
                itens);
    }

    private static String statusOperacional(Pedido pedido) {
        if (pedido.status == StatusPedido.RESERVADO || pedido.status == StatusPedido.BAIXADO) {
            if (pedido.checkoutEm != null) return "CONFERIDO";
            if (pedido.separadoEm != null) return "SEPARADO";
        }
        return pedido.status.name();
    }
}
