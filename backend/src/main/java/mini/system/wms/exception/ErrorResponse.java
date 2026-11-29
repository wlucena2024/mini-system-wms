package mini.system.wms.exception;

import java.time.LocalDateTime;
import java.util.List;

import jakarta.ws.rs.core.Response;

/**
 * Corpo de erro uniforme retornado por toda a camada de mappers (NFR-4):
 * {@code { status, error, message, timestamp, path, violations? }}.
 * Fornece fábricas compartilhadas para montar o corpo de forma consistente.
 */
public record ErrorResponse(
        int status,
        String error,
        String message,
        String timestamp,
        String path,
        List<Violation> violations) {

    /** Detalhe de uma violação de validação de campo. */
    public record Violation(String field, String message) {
    }

    /**
     * Monta um corpo de erro sem violações (erros de negócio/conflito/not found/500).
     */
    public static ErrorResponse of(Response.Status status, String message, String path) {
        return new ErrorResponse(
                status.getStatusCode(),
                status.getReasonPhrase(),
                message,
                LocalDateTime.now().toString(),
                path,
                null);
    }

    /**
     * Monta um corpo de erro com a lista de violações de validação (HTTP 422).
     */
    public static ErrorResponse withViolations(
            Response.Status status, String message, String path, List<Violation> violations) {
        return new ErrorResponse(
                status.getStatusCode(),
                status.getReasonPhrase(),
                message,
                LocalDateTime.now().toString(),
                path,
                violations);
    }
}
