package mini.system.wms.exception;

/**
 * Falha de autenticacao (credenciais invalidas, token ausente/expirado, usuario
 * ou armazem bloqueado). Mapeada para HTTP 401.
 */
public class AutenticacaoException extends RuntimeException {

    public AutenticacaoException(String message) {
        super(message);
    }
}
