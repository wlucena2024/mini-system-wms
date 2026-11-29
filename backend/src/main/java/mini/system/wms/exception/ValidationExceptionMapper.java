package mini.system.wms.exception;

import java.util.ArrayList;
import java.util.List;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

import org.jboss.logging.Logger;

/**
 * Mapeia {@link ConstraintViolationException} (Bean Validation) para HTTP 422
 * com a lista de {@code violations}. Esta é uma substituição deliberada do
 * mapper embutido do RESTEasy Reactive, que retornaria 400 (AC-14/NFR-4): assim
 * o contrato de erro fica uniforme entre falhas de negócio e de validação.
 * O {@code field} é a última propriedade do caminho (leaf property path).
 */
@Provider
public class ValidationExceptionMapper implements ExceptionMapper<ConstraintViolationException> {

    /** HTTP 422 Unprocessable Entity — não há constante em Response.Status. */
    private static final int UNPROCESSABLE_ENTITY = 422;

    private static final Logger LOG = Logger.getLogger(ValidationExceptionMapper.class);

    @Context
    UriInfo uriInfo;

    @Override
    public Response toResponse(ConstraintViolationException exception) {
        List<ErrorResponse.Violation> violations = new ArrayList<>();
        for (ConstraintViolation<?> violation : exception.getConstraintViolations()) {
            violations.add(new ErrorResponse.Violation(
                    leafPropertyPath(violation.getPropertyPath()),
                    violation.getMessage()));
        }
        LOG.warnf("Falha de validação: %d violação(ões)", violations.size());

        ErrorResponse body = new ErrorResponse(
                UNPROCESSABLE_ENTITY,
                "Unprocessable Entity",
                "Falha de validação",
                java.time.LocalDateTime.now().toString(),
                uriInfo != null ? uriInfo.getPath() : null,
                violations);
        return Response.status(UNPROCESSABLE_ENTITY)
                .entity(body)
                .type(MediaType.APPLICATION_JSON)
                .build();
    }

    /** Extrai o último nó do caminho da propriedade violada. */
    private static String leafPropertyPath(Path path) {
        String leaf = null;
        for (Path.Node node : path) {
            leaf = node.getName();
        }
        return leaf;
    }
}
