package mini.system.wms.integracao;

import java.util.concurrent.TimeUnit;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import org.jboss.logging.Logger;
import org.jboss.resteasy.reactive.server.ServerResponseFilter;

@ApplicationScoped
public class IntegracaoFiltroLog {
    private static final Logger LOG = Logger.getLogger(IntegracaoFiltroLog.class);
    private final IntegracaoRequisicao requisicao;
    private final IntegracaoLogs logs;

    public IntegracaoFiltroLog(IntegracaoRequisicao requisicao, IntegracaoLogs logs) {
        this.requisicao = requisicao;
        this.logs = logs;
    }

    @ServerResponseFilter
    public void registrar(ContainerRequestContext entrada, ContainerResponseContext saida) {
        if (!entrada.getUriInfo().getPath().matches("^/?api/integracao/v1(?:/.*)?$")) return;
        var acesso = requisicao.acesso();
        if (acesso == null) return;
        try {
            String payload = requisicao.payload();
            if (payload == null && !entrada.getUriInfo().getQueryParameters().isEmpty()) {
                payload = logs.serializar(entrada.getUriInfo().getQueryParameters());
            }
            logs.entrada(acesso.unidade().id, acesso.nome(),
                    requisicao.evento() == null ? "REQUISICAO" : requisicao.evento(),
                    entrada.getMethod(), entrada.getUriInfo().getPath(), saida.getStatus(),
                    TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - requisicao.inicio()),
                    payload, saida.getEntity());
        } catch (RuntimeException erro) {
            LOG.errorf("Falha ao gravar log de entrada da unidade %d (%s).",
                    acesso.unidade().id, erro.getClass().getSimpleName());
        }
    }
}
