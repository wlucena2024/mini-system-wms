package mini.system.wms.api.dto.financeiro;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Resumo financeiro de um período: o que entrou em estoque (recebimentos
 * confirmados, a valor de nota) e o que saiu em vendas (pedidos efetivos, a
 * valor unitário do pedido), com o total movimentado em dinheiro.
 */
public record ResumoFinanceiroResponse(
        BigDecimal entradas,
        BigDecimal vendasFisico,
        BigDecimal vendasVirtual,
        BigDecimal vendas,
        BigDecimal totalMovimentado,
        LocalDate inicio,
        LocalDate fim) {
}
