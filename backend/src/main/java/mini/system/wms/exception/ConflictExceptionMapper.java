package mini.system.wms.exception;

import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

import org.jboss.logging.Logger;

/**
 * Mapeia {@link ConflictException} para HTTP 409 com o corpo uniforme.
 */
@Provider
public class ConflictExceptionMapper implements ExceptionMapper<ConflictException> {

    private static final Logger LOG = Logger.getLogger(ConflictExceptionMapper.class);

    @Context
    UriInfo uriInfo;

    @Override
    public Response toResponse(ConflictException exception) {
        LOG.warnf("Conflito: %s", exception.getMessage());
        ErrorResponse body = ErrorResponse.of(
                Response.Status.CONFLICT,
                exception.getMessage(),
                uriInfo != null ? uriInfo.getPath() : null);
        return Response.status(Response.Status.CONFLICT)
                .entity(body)
                .type(MediaType.APPLICATION_JSON)
                .build();
    }
}
