package mini.system.wms.integracao;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.net.URI;
import java.net.URLEncoder;
import java.util.Base64;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import jakarta.enterprise.context.ApplicationScoped;

import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.HttpClientOptions;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.http.RequestOptions;
import io.vertx.core.net.SocketAddress;

@ApplicationScoped
class IntegracaoHttp {
    record Resultado(int status, String resposta) {}

    private static final int LIMITE_RESPOSTA = 65_536;
    private final Vertx vertx;
    private final IntegracaoSegredo segredos;

    IntegracaoHttp(Vertx vertx, IntegracaoSegredo segredos) {
        this.vertx = vertx;
        this.segredos = segredos;
    }

    Resultado enviar(IntegracaoFila.Entrega entrega) {
        try {
            URI endereco = IntegracaoEndereco.validar(entrega.url());
            var ip = IntegracaoEndereco.resolver(endereco);
            String caminho = endereco.getRawPath() == null || endereco.getRawPath().isEmpty() ? "/" : endereco.getRawPath();
            if (endereco.getRawQuery() != null) caminho += "?" + endereco.getRawQuery();
            var opcoes = new RequestOptions().setHost(endereco.getHost()).setPort(443).setSsl(true)
                    .setServer(SocketAddress.inetSocketAddress(443, ip.getHostAddress())).setURI(caminho)
                    .setMethod(HttpMethod.valueOf(entrega.metodo())).setFollowRedirects(false).setTimeout(8000);

            String segredo = segredos.decifrar(entrega.segredo());
            String autorizacao = switch (entrega.autenticacao()) {
                case NENHUMA -> null;
                case BEARER -> "Bearer " + segredo;
                case BASIC -> "Basic " + Base64.getEncoder().encodeToString((entrega.usuario() + ":" + segredo).getBytes(UTF_8));
            };
            String payload = entrega.contentType().startsWith("application/x-www-form-urlencoded")
                    ? "payload=" + URLEncoder.encode(entrega.payload(), UTF_8) : entrega.payload();

            var client = vertx.createHttpClient(new HttpClientOptions().setVerifyHost(true)
                    .setTrustAll(false).setConnectTimeout(5000).setKeepAlive(false));
            try {
                var resultado = new CompletableFuture<Resultado>();
                client.request(opcoes).onFailure(resultado::completeExceptionally).onSuccess(requisicao -> {
                    requisicao.putHeader("Content-Type", entrega.contentType())
                            .putHeader("Accept", "application/json, text/plain, */*")
                            .putHeader("Idempotency-Key", entrega.eventoId().toString())
                            .putHeader("X-PonteWMS-Evento", entrega.evento());
                    if (autorizacao != null) requisicao.putHeader("Authorization", autorizacao);
                    requisicao.send(Buffer.buffer(payload)).onFailure(resultado::completeExceptionally).onSuccess(resposta -> {
                        var dados = Buffer.buffer();
                        resposta.exceptionHandler(resultado::completeExceptionally);
                        resposta.handler(parte -> {
                            int restante = LIMITE_RESPOSTA - dados.length();
                            if (parte.length() > restante) {
                                if (restante > 0) dados.appendBuffer(parte, 0, restante);
                                resultado.complete(new Resultado(resposta.statusCode(), dados.toString() + "\n[resposta truncada]"));
                                requisicao.reset();
                            } else {
                                dados.appendBuffer(parte);
                            }
                        });
                        resposta.endHandler(vazio -> resultado.complete(new Resultado(resposta.statusCode(), dados.toString())));
                    });
                });
                Resultado retornado = resultado.get(12, TimeUnit.SECONDS);
                String resposta = retornado.resposta();
                if (autorizacao != null) resposta = resposta.replace(autorizacao, "[oculto]");
                if (segredo != null) resposta = resposta.replace(segredo, "[oculto]");
                return new Resultado(retornado.status(), resposta);
            } finally {
                client.close();
            }
        } catch (mini.system.wms.exception.BusinessException bloqueado) {
            return new Resultado(422, bloqueado.getMessage());
        } catch (InterruptedException interrompido) {
            Thread.currentThread().interrupt();
            return new Resultado(0, "Envio interrompido.");
        } catch (Exception falha) {
            return new Resultado(0, "O destino não respondeu dentro dos limites da conexão HTTPS.");
        }
    }
}
