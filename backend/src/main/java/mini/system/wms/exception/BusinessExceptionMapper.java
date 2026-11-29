package mini.system.wms.exception;

import jakarta.annotation.Priority;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

import org.jboss.logging.Logger;

/**
 * Mapeia {@link BusinessException} (e subtipos, como
 * {@link SaldoInsuficienteException}) para HTTP 422 com o corpo uniforme.
 * Condições esperadas de negócio são logadas em WARN.
 */
@Provider
@Priority(1)
public class BusinessExceptionMapper implements ExceptionMapper<BusinessException> {

    /** HTTP 422 Unprocessable Entity — não há constante em Response.Status. */
    private static final int UNPROCESSABLE_ENTITY = 422;

    private static final Logger LOG = Logger.getLogger(BusinessExceptionMapper.class);

    @Context
    UriInfo uriInfo;

    @Override
    public Response toResponse(BusinessException exception) {
        LOG.warnf("Regra de negócio violada: %s", exception.getMessage());
        ErrorResponse body = new ErrorResponse(
                UNPROCESSABLE_ENTITY,
                "Unprocessable Entity",
                exception.getMessage(),
                java.time.LocalDateTime.now().toString(),
                uriInfo != null ? uriInfo.getPath() : null,
                null);
        return Response.status(UNPROCESSABLE_ENTITY)
                .entity(body)
                .type(MediaType.APPLICATION_JSON)
                .build();
    }
}
