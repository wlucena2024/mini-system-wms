package mini.system.wms.exception;

import java.sql.SQLException;

import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

import org.jboss.logging.Logger;

/**
 * Mapper de último recurso para qualquer {@link Throwable} não tratado pelos
 * mappers específicos. Retorna 500 genérico (sem vazar stack trace), logando em
 * ERROR.
 *
 * <p>Resolução de MEDIUM-1 (disputa de lock → 409): antes de cair no 500, o
 * mapper percorre toda a cadeia de causas procurando uma {@link SQLException}.
 * Se o {@code SQLState} for "40P01" (deadlock_detected) ou "55P03"
 * (lock_not_available), responde 409 com o corpo uniforme e a mensagem
 * "operação concorrente, tente novamente". Esse unwrap do SQLState no fallback
 * é o mecanismo de mapeamento: os serviços NÃO dependem de capturar
 * PessimisticLockException/LockTimeoutException.</p>
 *
 * <p>NOTA sobre lock_timeout (55P03): o mapeamento lock-timeout → 409 só
 * dispara quando o banco tem {@code lock_timeout}/{@code statement_timeout}
 * configurado; caso contrário, um lock em disputa bloqueia indefinidamente e
 * nenhuma SQLException 55P03 é gerada. O {@code application.properties} é
 * deixado intencionalmente inalterado nesta fase, então o 40P01 (deadlock,
 * sempre detectado pelo PostgreSQL) é o gatilho prático; o 55P03 passa a valer
 * assim que um timeout de lock for configurado no banco.</p>
 */
@Provider
public class FallbackExceptionMapper implements ExceptionMapper<Throwable> {

    /** PostgreSQL SQLState: deadlock detectado. */
    private static final String SQLSTATE_DEADLOCK = "40P01";

    /** PostgreSQL SQLState: lock não disponível (lock_timeout atingido). */
    private static final String SQLSTATE_LOCK_NOT_AVAILABLE = "55P03";

    private static final Logger LOG = Logger.getLogger(FallbackExceptionMapper.class);

    @Context
    UriInfo uriInfo;

    @Override
    public Response toResponse(Throwable exception) {
        String path = uriInfo != null ? uriInfo.getPath() : null;

        if (exception instanceof jakarta.ws.rs.WebApplicationException http) {
            return http.getResponse();
        }

        for (Throwable cause = exception; cause != null && cause.getCause() != cause; cause = cause.getCause()) {
            if (cause instanceof org.hibernate.exception.ConstraintViolationException violation) {
                String restricao = violation.getConstraintName();
                String mensagem = "uq_produto_unidade_ean13".equals(restricao)
                        || "uq_produto_embalagem_unidade_ean".equals(restricao)
                        ? "Este código de barras já está cadastrado nesta unidade."
                        : ("uq_recebimento_unidade_nota".equals(restricao) || "uq_recebimento_fornecedor_nota".equals(restricao))
                            ? "Já existe um recebimento para esta nota fiscal e fornecedor."
                        : "ux_expedicao_nfe".equals(restricao)
                            ? "Esta chave de NF-e já foi registrada em outra expedição."
                        : "uq_integracao_destino_nome_em_uso".equals(restricao)
                            ? "Já existe uma integração com este nome."
                            : "uq_armazem_slug".equals(restricao) ? "Este slug já está em uso."
                            : "uq_entidade_mestre_documento".equals(restricao) ? "Já existe uma entidade com este CPF ou CNPJ nesta unidade."
                            : "uq_previsao_referencia".equals(restricao) ? "Já existe uma previsão com esta referência para o fornecedor." : null;
                if (mensagem != null) {
                    return Response.status(Response.Status.CONFLICT)
                            .entity(ErrorResponse.of(Response.Status.CONFLICT, mensagem, path))
                            .type(MediaType.APPLICATION_JSON).build();
                }
            }
        }

        SQLException sqlException = findSqlException(exception);
        if (sqlException != null) {
            String sqlState = sqlException.getSQLState();
            if (SQLSTATE_DEADLOCK.equals(sqlState) || SQLSTATE_LOCK_NOT_AVAILABLE.equals(sqlState)) {
                LOG.warnf("Disputa de lock concorrente (SQLState %s), retornando 409", sqlState);
                ErrorResponse conflictBody = ErrorResponse.of(
                        Response.Status.CONFLICT,
                        "operação concorrente, tente novamente",
                        path);
                return Response.status(Response.Status.CONFLICT)
                        .entity(conflictBody)
                        .type(MediaType.APPLICATION_JSON)
                        .build();
            }
        }

        LOG.error("Erro não tratado", exception);
        ErrorResponse body = ErrorResponse.of(
                Response.Status.INTERNAL_SERVER_ERROR,
                "Erro interno do servidor",
                path);
        return Response.status(Response.Status.INTERNAL_SERVER_ERROR)
                .entity(body)
                .type(MediaType.APPLICATION_JSON)
                .build();
    }

    /**
     * Percorre toda a cadeia de causas (getCause) procurando a primeira
     * {@link SQLException}.
     */
    private static SQLException findSqlException(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof SQLException sqlException) {
                return sqlException;
            }
            Throwable cause = current.getCause();
            if (cause == current) {
                break;
            }
            current = cause;
        }
        return null;
    }
}
