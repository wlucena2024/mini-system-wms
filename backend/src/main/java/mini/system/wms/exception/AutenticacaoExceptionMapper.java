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
 * Mapeia {@link AutenticacaoException} para HTTP 401 com o corpo de erro uniforme.
 */
@Provider
@Priority(1)
public class AutenticacaoExceptionMapper implements ExceptionMapper<AutenticacaoException> {

    private static final Logger LOG = Logger.getLogger(AutenticacaoExceptionMapper.class);

    @Context
    UriInfo uriInfo;

    @Override
    public Response toResponse(AutenticacaoException exception) {
        LOG.debugf("Autenticacao: %s", exception.getMessage());
        ErrorResponse body = ErrorResponse.of(
                Response.Status.UNAUTHORIZED, exception.getMessage(), uriInfo != null ? uriInfo.getPath() : null);
        return Response.status(Response.Status.UNAUTHORIZED)
                .entity(body)
                .type(MediaType.APPLICATION_JSON)
                .build();
    }
}
