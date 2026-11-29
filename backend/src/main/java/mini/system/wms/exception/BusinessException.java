package mini.system.wms.exception;

/**
 * Exceção base para violações de regra de negócio. Mapeada para HTTP 422
 * (Unprocessable Entity) pelo {@code BusinessExceptionMapper}.
 */
public class BusinessException extends RuntimeException {

    public BusinessException(String message) {
        super(message);
    }
}
