package mini.system.wms.exception;

/**
 * Lançada em conflitos de estado: sigla/código/número duplicado, transição de
 * status inválida, segunda expedição para um pedido, ou disputa de lock
 * concorrente. Mapeada para HTTP 409.
 */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}
