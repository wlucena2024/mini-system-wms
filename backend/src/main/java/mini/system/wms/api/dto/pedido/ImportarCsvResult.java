package mini.system.wms.api.dto.pedido;

import java.util.List;

/**
 * Resultado da importação de pedido via CSV. Em caso de falha, {@code erros}
 * lista as linhas problemáticas (import atômico: tudo-ou-nada).
 */
public record ImportarCsvResult(
        boolean sucesso,
        Long pedidoId,
        String numero,
        int linhasProcessadas,
        List<ErroLinha> erros) {

    /**
     * Erro de uma linha específica do CSV (número de linha 1-based).
     */
    public record ErroLinha(int linha, String mensagem) {
    }
}
