package mini.system.wms.api.dto.expedicao;

import jakarta.validation.constraints.NotNull;

/**
 * Payload de criação de expedição, vinculada a um pedido.
 */
public record CadastroExpedicaoRequest(
        @NotNull Long pedidoId,
        String transportadora,
        String observacao, @jakarta.validation.constraints.Positive Long transportadoraId) {
    public CadastroExpedicaoRequest(Long pedidoId, String transportadora, String observacao) {
        this(pedidoId, transportadora, observacao, null);
    }
}
