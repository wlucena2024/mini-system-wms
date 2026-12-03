package mini.system.wms.api.dto.pedido;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import mini.system.wms.entity.enums.TipoPedido;

/**
 * Payload de criação de pedido. Não há campo {@code numero}: a numeração é
 * sempre automática via estratégia (NIT-3).
 */
public record CadastroPedidoRequest(
        @NotNull TipoPedido tipo,
        String cliente,
        String plataforma,
        String numeroExterno,
        @NotEmpty List<@NotNull @Valid ItemRequest> itens,
        mini.system.wms.entity.enums.CanalPedido canalOperacional, @Positive Long clienteId) {

    public CadastroPedidoRequest(TipoPedido tipo, String cliente, String plataforma, String numeroExterno,
            List<ItemRequest> itens, mini.system.wms.entity.enums.CanalPedido canalOperacional) {
        this(tipo, cliente, plataforma, numeroExterno, itens, canalOperacional, null);
    }

    public CadastroPedidoRequest(TipoPedido tipo, String cliente, String plataforma, String numeroExterno,
            List<ItemRequest> itens) {
        this(tipo, cliente, plataforma, numeroExterno, itens, null);
    }

    /**
     * Item do pedido: produto e quantidade.
     */
    public record ItemRequest(
            @NotNull Long produtoId,
            @Positive int quantidade) {
    }
}
