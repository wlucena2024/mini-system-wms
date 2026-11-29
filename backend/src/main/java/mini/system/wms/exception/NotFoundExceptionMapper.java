package mini.system.wms.exception;

import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

import org.jboss.logging.Logger;

/**
 * Mapeia {@link EntityNotFoundException} para HTTP 404 com o corpo uniforme.
 */
@Provider
public class NotFoundExceptionMapper implements ExceptionMapper<EntityNotFoundException> {

    private static final Logger LOG = Logger.getLogger(NotFoundExceptionMapper.class);

    @Context
    UriInfo uriInfo;

    @Override
    public Response toResponse(EntityNotFoundException exception) {
        LOG.warnf("Recurso não encontrado: %s", exception.getMessage());
        ErrorResponse body = ErrorResponse.of(
                Response.Status.NOT_FOUND,
                exception.getMessage(),
                uriInfo != null ? uriInfo.getPath() : null);
        return Response.status(Response.Status.NOT_FOUND)
                .entity(body)
                .type(MediaType.APPLICATION_JSON)
                .build();
    }
}
