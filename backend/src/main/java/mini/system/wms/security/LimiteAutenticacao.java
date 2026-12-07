package mini.system.wms.security;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.security.GeneralSecurityException;
import java.util.HexFormat;
import java.util.concurrent.ThreadLocalRandom;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.vertx.core.http.HttpServerRequest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import mini.system.wms.exception.ErrorResponse;

/** Registra a tentativa antes de comparar senhas, em transação independente. */
@ApplicationScoped
public class LimiteAutenticacao {
    private record Limite(String nome, String chave, int maximo, int janela) {}
    private record Bloqueio(String regra, long segundos, boolean novo) {}

    private static final Logger LOG = Logger.getLogger(LimiteAutenticacao.class);
    private static final String UPSERT = """
            insert into public.limite_autenticacao as atual (chave, tentativas, expira_em)
            values (:chave, 1, statement_timestamp() + make_interval(secs => :janela))
            on conflict (chave) do update set
                tentativas = case when atual.expira_em <= statement_timestamp() then 1 else atual.tentativas + 1 end,
                expira_em = case when atual.expira_em <= statement_timestamp() then excluded.expira_em else atual.expira_em end
            where atual.expira_em <= statement_timestamp() or atual.tentativas <= :maximo
            returning tentativas, ceil(extract(epoch from expira_em - statement_timestamp()))
            """;

    private final EntityManager em;
    private final HttpServerRequest http;
    private final SecretKeySpec segredo;
    private final int porOrigem;
    private final int porConta;
    private final int porContaEOrigem;
    private final int porOperador;

    public LimiteAutenticacao(EntityManager em, HttpServerRequest http,
            @ConfigProperty(name = "wms.jwt.secret") String segredo,
            @ConfigProperty(name = "wms.auth.limite-origem") int porOrigem,
            @ConfigProperty(name = "wms.auth.limite-conta") int porConta,
            @ConfigProperty(name = "wms.auth.limite-conta-origem") int porContaEOrigem,
            @ConfigProperty(name = "wms.auth.limite-operador") int porOperador) {
        this.em = em;
        this.http = http;
        this.segredo = new SecretKeySpec(segredo.getBytes(UTF_8), "HmacSHA256");
        this.porOrigem = validar(porOrigem);
        this.porConta = validar(porConta);
        this.porContaEOrigem = validar(porContaEOrigem);
        this.porOperador = validar(porOperador);
    }

    public void verificarLogin(String login) {
        var origem = http.remoteAddress();
        String endereco = origem == null ? "desconhecida" : origem.host();
        verificar("login",
                new Limite("origem", endereco, porOrigem, 60),
                new Limite("conta_origem", login + "\n" + endereco, porContaEOrigem, 300),
                new Limite("conta", login, porConta, 300));
    }

    public void verificarReabertura(String login, Long operador) {
        verificar("reabertura",
                new Limite("operador", operador.toString(), porOperador, 300),
                new Limite("conta_operador", login + "\n" + operador, porContaEOrigem, 300),
                new Limite("conta", login, porConta, 300));
    }

    public void verificarRepasse(String login) {
        verificar("repasse_licencas", new Limite("conta", login, porConta, 300));
    }

    private void verificar(String operacao, Limite... limites) {
        var bloqueio = QuarkusTransaction.requiringNew().call(() -> {
            if (ThreadLocalRandom.current().nextInt(64) == 0) limparExpirados();
            for (var limite : limites) {
                var atual = consumir(operacao, limite);
                if (atual != null) return atual;
            }
            return null;
        });
        if (bloqueio == null) return;
        if (bloqueio.novo()) {
            LOG.warnf("AUTENTICACAO_LIMITADA operacao=%s regra=%s espera_segundos=%d",
                    operacao, bloqueio.regra(), bloqueio.segundos());
        }
        var erro = ErrorResponse.of(Response.Status.TOO_MANY_REQUESTS,
                "Muitas tentativas. Aguarde " + bloqueio.segundos() + " segundos antes de tentar novamente.", http.path());
        throw new WebApplicationException(Response.status(429).type(MediaType.APPLICATION_JSON)
                .header("Retry-After", bloqueio.segundos()).header("Cache-Control", "no-store").entity(erro).build());
    }

    private Bloqueio consumir(String operacao, Limite limite) {
        String chave = resumir(operacao + "\n" + limite.nome() + "\n" + limite.chave());
        var linha = (Object[]) em.createNativeQuery(UPSERT).setParameter("chave", chave)
                .setParameter("janela", limite.janela()).setParameter("maximo", limite.maximo()).getSingleResultOrNull();
        if (linha != null) {
            if (((Number) linha[0]).intValue() <= limite.maximo()) return null;
            return new Bloqueio(limite.nome(), segundos(linha[1]), true);
        }
        var restante = em.createNativeQuery("""
                select ceil(extract(epoch from expira_em - statement_timestamp()))
                from public.limite_autenticacao where chave = :chave
                """).setParameter("chave", chave).getSingleResult();
        return new Bloqueio(limite.nome(), segundos(restante), false);
    }

    private void limparExpirados() {
        em.createNativeQuery("""
                delete from public.limite_autenticacao where chave in (
                    select chave from public.limite_autenticacao where expira_em <= statement_timestamp()
                    order by expira_em limit 300 for update skip locked
                )
                """).executeUpdate();
    }

    private String resumir(String valor) {
        try {
            Mac mac = Mac.getInstance(segredo.getAlgorithm());
            mac.init(segredo);
            return HexFormat.of().formatHex(mac.doFinal(valor.getBytes(UTF_8)));
        } catch (GeneralSecurityException erro) {
            throw new IllegalStateException("Não foi possível identificar o limite de autenticação.", erro);
        }
    }

    private static long segundos(Object valor) {
        return Math.max(1, ((Number) valor).longValue());
    }

    private static int validar(int maximo) {
        if (maximo < 1 || maximo > 100_000) throw new IllegalArgumentException("Limite de autenticação inválido.");
        return maximo;
    }
}
