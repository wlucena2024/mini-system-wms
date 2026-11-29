package mini.system.wms.exception;

/**
 * Lançada quando uma SAIDA ou RESERVA deixaria o saldo relevante negativo
 * (FR-4/A-1). Mapeada para HTTP 422 via a hierarquia de {@link BusinessException}.
 */
public class SaldoInsuficienteException extends BusinessException {

    public SaldoInsuficienteException(String message) {
        super(message);
    }
}
