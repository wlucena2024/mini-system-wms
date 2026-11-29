package mini.system.wms.exception;

/**
 * Lançada quando uma entidade referenciada não existe (ex.: unidadeMedidaId ou
 * produtoId inexistente). Mapeada para HTTP 404.
 */
public class EntityNotFoundException extends RuntimeException {

    public EntityNotFoundException(String message) {
        super(message);
    }
}
