package mini.system.wms.integracao;

import java.util.concurrent.TimeUnit;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import org.jboss.logging.Logger;
import mini.system.wms.security.RotaUnidade;
import org.jboss.resteasy.reactive.server.ServerResponseFilter;

@ApplicationScoped
public class IntegracaoFiltroLog {
    private static final Logger LOG = Logger.getLogger(IntegracaoFiltroLog.class);
    private final IntegracaoRequisicao requisicao;
    private final IntegracaoLogs logs;
    private final RotaUnidade unidade;

    public IntegracaoFiltroLog(IntegracaoRequisicao requisicao, IntegracaoLogs logs, RotaUnidade unidade) {
        this.requisicao = requisicao;
        this.logs = logs;
        this.unidade = unidade;
    }

    @ServerResponseFilter
    public void registrar(ContainerRequestContext entrada, ContainerResponseContext saida) {
        String rota = entrada.getUriInfo().getPath();
        if (!rota.matches("^/?api/integracao/v1(?:/.*)?$")) return;
        var acesso = requisicao.acesso();
        if (acesso == null) return;
        try {
            boolean dadosMestres = rota.matches("^/?api/integracao/v1/dados-mestres(?:/.*)?$");
            String payload = dadosMestres ? null : requisicao.payload();
            if (!dadosMestres && payload == null && !entrada.getUriInfo().getQueryParameters().isEmpty()) {
                payload = logs.serializar(entrada.getUriInfo().getQueryParameters());
            }
            logs.entrada(acesso.unidade().id, acesso.nome(),
                    requisicao.evento() == null ? "REQUISICAO" : requisicao.evento(),
                    entrada.getMethod(), unidade.caminho(entrada.getUriInfo().getPath()), saida.getStatus(),
                    TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - requisicao.inicio()),
                    payload, dadosMestres ? null : saida.getEntity());
        } catch (RuntimeException erro) {
            LOG.errorf("Falha ao gravar log de entrada da unidade %d (%s).",
                    acesso.unidade().id, erro.getClass().getSimpleName());
        }
    }
}
