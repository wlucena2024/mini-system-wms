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
        @NotEmpty @Valid List<ItemRequest> itens) {

    /**
     * Item do pedido: produto e quantidade.
     */
    public record ItemRequest(
            @NotNull Long produtoId,
            @Positive int quantidade) {
    }
}
