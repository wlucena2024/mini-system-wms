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
 * Mapeia {@link AcessoNegadoException} para HTTP 403 com o corpo de erro uniforme.
 */
@Provider
@Priority(1)
public class AcessoNegadoExceptionMapper implements ExceptionMapper<AcessoNegadoException> {

    private static final Logger LOG = Logger.getLogger(AcessoNegadoExceptionMapper.class);

    @Context
    UriInfo uriInfo;

    @Override
    public Response toResponse(AcessoNegadoException exception) {
        LOG.debugf("AcessoNegado: %s", exception.getMessage());
        ErrorResponse body = ErrorResponse.of(
                Response.Status.FORBIDDEN, exception.getMessage(), uriInfo != null ? uriInfo.getPath() : null);
        return Response.status(Response.Status.FORBIDDEN)
                .entity(body)
                .type(MediaType.APPLICATION_JSON)
                .build();
    }
}
