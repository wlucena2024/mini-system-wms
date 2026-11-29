package mini.system.wms.exception;

import java.util.List;

import mini.system.wms.api.dto.pedido.ImportarCsvResult.ErroLinha;

/**
 * Sinaliza a rejeição atômica de um import de pedido via CSV (§2.7). É lançada
 * pelo serviço para forçar o rollback da transação quando QUALQUER linha é
 * inválida (ou o corpo está vazio), carregando todas as linhas problemáticas
 * para que o resource monte o corpo 422 com o {@code ImportarCsvResult}.
 *
 * <p>Estende {@link BusinessException} para manter a semântica 422; o
 * {@code PedidoResource} a captura para retornar o resultado detalhado por
 * linha em vez do corpo uniforme simples.</p>
 */
public class CsvImportException extends BusinessException {

    private final transient List<ErroLinha> erros;

    public CsvImportException(List<ErroLinha> erros) {
        super("Import CSV rejeitado: " + erros.size() + " linha(s) com erro.");
        this.erros = erros;
    }

    public List<ErroLinha> getErros() {
        return erros;
    }
}
