package mini.system.wms.security;

import java.net.URI;

import jakarta.annotation.Priority;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.container.ContainerResponseContext;
import org.jboss.resteasy.reactive.server.ServerResponseFilter;
import mini.system.wms.exception.ErrorResponse;
import jakarta.ws.rs.container.PreMatching;
import jakarta.ws.rs.ext.Provider;

@Provider
@PreMatching
@Priority(Priorities.AUTHENTICATION - 10)
public class RotaUnidadeFilter implements ContainerRequestFilter {
    private final RotaUnidade unidade;

    public RotaUnidadeFilter(RotaUnidade unidade) {
        this.unidade = unidade;
    }

    @ServerResponseFilter
    public void preservarCaminho(ContainerResponseContext resposta) {
        if (unidade.slug() != null && resposta.getEntity() instanceof ErrorResponse erro) {
            resposta.setEntity(new ErrorResponse(erro.status(), erro.error(), erro.message(), erro.timestamp(),
                    unidade.caminho(erro.path()), erro.violations()));
        }
    }

    @Override
    public void filter(ContainerRequestContext contexto) {
        URI requisicao = contexto.getUriInfo().getRequestUri();
        String caminho = requisicao.getRawPath();
        String[] partes = caminho.split("/", 5);
        if (partes.length < 4 || !"api".equals(partes[1]) || !RotaUnidade.slugDisponivelParaCadastro(partes[2])
                || !RotaUnidade.OPERACOES.contains(partes[3])) return;

        String rota = partes[3] + (partes.length == 5 ? "/" + partes[4] : "");
        if (rota.equals("integracoes/v1") || rota.startsWith("integracoes/v1/")) {
            rota = "integracao" + rota.substring("integracoes".length());
        }
        String consulta = requisicao.getRawQuery();
        unidade.iniciar(partes[2], caminho);
        contexto.setRequestUri(requisicao.resolve("/api/" + rota + (consulta == null ? "" : "?" + consulta)));
    }
}
