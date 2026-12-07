package mini.system.wms.service;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import mini.system.wms.exception.AcessoNegadoException;

@ApplicationScoped
public class AsaasLicencas {
    static final String COMPRA = "pontewms-licencas-";
    static final String SAQUE = "pontewms-saque-";
    private static final ZoneId BRASIL = ZoneId.of("America/Sao_Paulo");

    record Destino(String id, String nome, String tipo, String chave) {
        String mascara() {
            return "•••• " + chave.substring(Math.max(0, chave.length() - 4));
        }
    }

    static final class FalhaAsaas extends WebApplicationException {
        final boolean recusado;
        FalhaAsaas(boolean recusado) {
            super(respostaErro(recusado ? 422 : 503,
                    recusado ? "O Asaas recusou a solicitação. Confira a configuração da conta e os dados informados."
                    : "O Asaas não confirmou a solicitação. Use a consulta de situação antes de tentar novamente.",
                    recusado));
            this.recusado = recusado;
        }
    }

    private static Response respostaErro(int codigo, String mensagem, boolean recusado) {
        return Response.status(codigo).type(MediaType.APPLICATION_JSON).entity(Map.of("message", mensagem, "recusado", recusado)).build();
    }

    private final ObjectMapper json;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    @ConfigProperty(name = "wms.licencas.asaas.api-key") Optional<String> apiKey;
    @ConfigProperty(name = "wms.licencas.asaas.webhook-token") Optional<String> webhookToken;
    @ConfigProperty(name = "wms.licencas.asaas.sandbox", defaultValue = "true") boolean sandbox;
    @ConfigProperty(name = "wms.licencas.asaas.pix-corporativo") Optional<String> pixCorporativo;
    @ConfigProperty(name = "wms.licencas.asaas.pix-pessoal") Optional<String> pixPessoal;

    public AsaasLicencas(ObjectMapper json) {
        this.json = json;
    }

    boolean disponivel() {
        return apiKey.filter(key -> !key.isBlank()).isPresent()
                && webhookToken.filter(token -> token.length() >= 32).isPresent() && !apiKey.equals(webhookToken);
    }

    boolean homologacao() {
        return sandbox;
    }

    void validarWebhook(String token) {
        if (!disponivel() || token == null ||
                !MessageDigest.isEqual(webhookToken.orElseThrow().getBytes(StandardCharsets.UTF_8), token.getBytes(StandardCharsets.UTF_8))) {
            throw new AcessoNegadoException("Token do webhook inválido.");
        }
    }

    List<Destino> destinos() {
        List<Destino> destinos = new ArrayList<>();
        pixCorporativo.ifPresent(chave -> adicionarDestino(destinos, "CORPORATIVO", "Conta corporativa", chave));
        pixPessoal.ifPresent(chave -> adicionarDestino(destinos, "PESSOAL", "Conta pessoal", chave));
        return destinos;
    }

    private static void adicionarDestino(List<Destino> destinos, String id, String nome, String configurado) {
        var partes = configurado.split(":", 2);
        if (partes.length == 2 && List.of("CPF", "CNPJ", "PHONE", "EMAIL", "EVP").contains(partes[0])
                && !partes[1].isBlank()) {
            destinos.add(new Destino(id, nome, partes[0], partes[1].strip()));
        }
    }

    JsonNode criarCobranca(long armazemId, String nome, String documento, UUID id, int quantidade, BigDecimal total) {
        String referenciaCliente = "pontewms-unidade-" + UUID.nameUUIDFromBytes(
                (armazemId + ":" + documento).getBytes(StandardCharsets.UTF_8));
        String clienteId;
        try {
            JsonNode clientes = chamar("GET", "/customers?limit=2&externalReference=" + referenciaCliente, null).path("data");
            if (!clientes.isArray() || clientes.size() > 1) throw new FalhaAsaas(true);
            JsonNode registro = clientes.isEmpty() ? chamar("POST", "/customers", Map.of(
                    "name", nome, "cpfCnpj", documento, "externalReference", referenciaCliente, "notificationDisabled", true))
                    : clientes.get(0);
            clienteId = idValido(registro.path("id").asText());
        } catch (FalhaAsaas erro) {
            // Nenhuma cobrança foi enviada nesta etapa, mesmo se o cadastro do cliente tiver sido criado.
            throw new FalhaAsaas(true);
        }
        return chamar("POST", "/payments", Map.of("customer", clienteId,
                "billingType", "PIX", "value", total, "dueDate", LocalDate.now(BRASIL).plusDays(3).toString(),
                "description", quantidade + " licença(s) PonteWMS", "externalReference", COMPRA + id));
    }

    JsonNode buscarCobranca(UUID id) {
        var dados = chamar("GET", "/payments?limit=2&externalReference=" + COMPRA + id, null).path("data");
        if (dados.size() > 1) throw new FalhaAsaas(false);
        return dados.isEmpty() ? null : pagamento(dados.get(0).path("id").asText());
    }

    JsonNode pagamento(String id) {
        return chamar("GET", "/payments/" + idValido(id), null);
    }

    BigDecimal saldo() {
        JsonNode saldo = chamar("GET", "/finance/balance", null).path("balance");
        if (!saldo.isNumber()) throw new FalhaAsaas(false);
        return saldo.decimalValue();
    }

    JsonNode transferir(UUID id, BigDecimal valor, Destino destino) {
        return chamar("POST", "/transfers", Map.of("value", valor, "operationType", "PIX",
                "pixAddressKey", destino.chave(), "pixAddressKeyType", destino.tipo(),
                "externalReference", SAQUE + id, "description", "Repasse PonteWMS"));
    }

    JsonNode transferencia(String id) {
        return chamar("GET", "/transfers/" + idValido(id), null);
    }

    JsonNode buscarTransferencia(UUID id, java.time.Instant criada) {
        for (int offset = 0; offset < 500; offset += 100) {
            String data = criada.atZone(BRASIL).toLocalDate().minusDays(1).toString();
            JsonNode pagina = chamar("GET", "/transfers?limit=100&offset=" + offset + "&dateCreated%5Bge%5D=" + data, null);
            for (JsonNode item : pagina.path("data")) {
                if ((SAQUE + id).equals(item.path("externalReference").asText())) {
                    return transferencia(item.path("id").asText());
                }
            }
            if (!pagina.path("hasMore").asBoolean()) break;
        }
        return null;
    }

    static String idValido(String id) {
        if (!id.matches("[a-zA-Z0-9_-]{1,80}")) throw new FalhaAsaas(false);
        return id;
    }

    static String linkSeguro(String link) {
        try {
            URI uri = URI.create(link);
            String host = uri.getHost();
            if (link.length() <= 500 && uri.getUserInfo() == null && "https".equals(uri.getScheme()) && host != null
                    && (host.equals("asaas.com") || host.endsWith(".asaas.com"))) return link;
        } catch (IllegalArgumentException ignorado) {
            // Uma URL inválida não pode ser usada na tela de pagamento.
        }
        return null;
    }

    private JsonNode chamar(String metodo, String caminho, Map<String, ?> dados) {
        if (!disponivel()) throw new WebApplicationException(respostaErro(503, "A integração do Asaas ainda não foi configurada.", false));
        String base = sandbox ? "https://api-sandbox.asaas.com/v3" : "https://api.asaas.com/v3";
        try {
            HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(base + caminho))
                    .timeout(Duration.ofSeconds(10)).header("access_token", apiKey.orElseThrow()).header("User-Agent", "PonteWMS/1.0")
                    .header("Accept", "application/json");
            if (dados == null) request.GET();
            else request.header("Content-Type", "application/json").method(metodo,
                    HttpRequest.BodyPublishers.ofString(json.writeValueAsString(dados)));
            var resposta = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
            int codigo = resposta.statusCode();
            if (codigo < 200 || codigo >= 300) {
                throw new FalhaAsaas("POST".equals(metodo) && (codigo == 400 || codigo == 401 || codigo == 403 || codigo == 422));
            }
            JsonNode resultado = json.readTree(resposta.body());
            if (resultado == null || !resultado.isObject()) throw new FalhaAsaas(false);
            return resultado;
        } catch (InterruptedException erro) {
            Thread.currentThread().interrupt();
            throw new FalhaAsaas(false);
        } catch (IOException erro) {
            throw new FalhaAsaas(false);
        }
    }
}
