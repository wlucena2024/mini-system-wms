package mini.system.wms.exception;

/**
 * Usuario autenticado sem autorizacao para o recurso. Mapeada para HTTP 403.
 */
public class AcessoNegadoException extends RuntimeException {

    public AcessoNegadoException(String message) {
        super(message);
    }
}
