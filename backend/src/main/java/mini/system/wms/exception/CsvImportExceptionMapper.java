package mini.system.wms.exception;

import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

import mini.system.wms.api.dto.pedido.ImportarCsvResult;

@Provider
public class CsvImportExceptionMapper implements ExceptionMapper<CsvImportException> {

    @Override
    public Response toResponse(CsvImportException erro) {
        return Response.status(422)
                .type(MediaType.APPLICATION_JSON)
                .entity(new ImportarCsvResult(false, null, null, 0, erro.getErros()))
                .build();
    }
}
