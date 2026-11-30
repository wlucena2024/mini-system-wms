package mini.system.wms.api.dto.expedicao;

import java.time.LocalDateTime;
import java.util.List;

public record CheckoutResponse(Long pedidoId, String pedidoNumero, LocalDateTime concluidoEm, Long expedicaoId,
        List<Produto> produtos, List<Volume> volumes) {
    public record Produto(Long id, String codigo, String nome, String unidade, long previsto, long embalado) {}
    public record Volume(Long id, String codigo, boolean caixaFechada, LocalDateTime lidoEm, String lidoPor, List<Item> itens) {}
    public record Item(Long produtoId, int quantidade) {}
}
