package mini.system.wms.integracao;

import static mini.system.wms.integracao.IntegracaoTipos.*;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import mini.system.wms.exception.BusinessException;

@ApplicationScoped
public class IntegracaoLogs {
    private static final int LIMITE = 32_768;
    private static final Set<String> SIGILOS = Set.of("authorization", "proxyauthorization", "password", "senha",
            "segredo", "secret", "clientsecret", "apikey", "token", "accesstoken", "refreshtoken", "bearertoken",
            "cookie", "setcookie", "credencial", "credentials", "privatekey");
    private static final Pattern TEXTO_SIGILOSO = Pattern.compile(
            "(?i)\\b(Bearer|Basic) +[A-Za-z0-9_/+.=-]+|pwms_[A-Za-z0-9_-]+");
    private final EntityManager em;
    private final ObjectMapper json;

    public IntegracaoLogs(EntityManager em, ObjectMapper json) {
        this.em = em;
        this.json = json;
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void entrada(long unidade, String nome, String evento, String metodo, String rota, int status,
            long duracaoMs, String payload, Object resposta) {
        em.createNativeQuery("select public.wms_definir_unidade(?1)").setParameter(1, unidade).getSingleResult();
        registrar(Direcao.ENTRADA, nome, evento, metodo, rota, status, null, null, duracaoMs, payload,
                resposta instanceof String texto ? texto : serializar(resposta));
    }

    public void registrar(Direcao direcao, String nome, String evento, String metodo, String endpoint,
            int status, Integer tentativa, Long entrega, long duracaoMs, String payload, String resposta) {
        em.createNativeQuery("""
                insert into public.integracao_log
                    (direcao, integracao, evento, metodo, endpoint, status, tentativa, entrega_id, duracao_ms, payload, resposta)
                values (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10, ?11)
                """).setParameter(1, direcao.name()).setParameter(2, nome).setParameter(3, evento)
                .setParameter(4, metodo).setParameter(5, endpoint.length() > 1024 ? endpoint.substring(0, 1024) : endpoint)
                .setParameter(6, status).setParameter(7, tentativa)
                .setParameter(8, entrega).setParameter(9, duracaoMs)
                .setParameter(10, limpar(payload)).setParameter(11, limpar(resposta)).executeUpdate();
    }

    public List<Log> listar(Direcao direcao, int pagina) {
        if (pagina < 0 || pagina > 100_000) throw new BusinessException("Página inválida.");
        var consulta = em.createNativeQuery("""
                select id, criado_em, direcao, integracao, evento, metodo, endpoint, status, tentativa, entrega_id, duracao_ms,
                    null::text, null::text from public.integracao_log
                """ + (direcao == null ? "" : " where direcao = :direcao") + " order by id desc");
        if (direcao != null) consulta.setParameter("direcao", direcao.name());
        List<?> linhas = consulta.setFirstResult(pagina * 50).setMaxResults(50).getResultList();
        return linhas.stream().map(Object[].class::cast).map(IntegracaoLogs::montar).toList();
    }

    public Log detalhe(long id) {
        Object linha = em.createNativeQuery("""
                select id, criado_em, direcao, integracao, evento, metodo, endpoint, status, tentativa, entrega_id, duracao_ms,
                    payload, resposta from public.integracao_log where id = ?1
                """).setParameter(1, id).getSingleResultOrNull();
        if (linha == null) throw new mini.system.wms.exception.EntityNotFoundException("Log de integração não encontrado.");
        return montar((Object[]) linha);
    }

    private static Log montar(Object[] linha) {
        return new Log(IntegracaoSql.longo(linha[0]), IntegracaoSql.instante(linha[1]), Direcao.valueOf((String) linha[2]),
                (String) linha[3], (String) linha[4], (String) linha[5], (String) linha[6], IntegracaoSql.inteiro(linha[7]),
                IntegracaoSql.inteiro(linha[8]), IntegracaoSql.longo(linha[9]), IntegracaoSql.longo(linha[10]),
                (String) linha[11], (String) linha[12]);
    }

    String serializar(Object valor) {
        if (valor == null) return null;
        try {
            return json.writeValueAsString(valor);
        } catch (JsonProcessingException erro) {
            return "[resposta indisponível]";
        }
    }

    String limpar(String valor) {
        if (valor == null || valor.isBlank()) return null;
        // Não processa documentos grandes ou inválidos que pareçam JSON e possam conter credenciais.
        if (valor.length() > 256_000) return "[conteúdo excede o limite do log]";
        String texto = valor.replace(String.valueOf((char) 0), "");
        if (texto.stripLeading().startsWith("{") || texto.stripLeading().startsWith("[")) {
            try {
                JsonNode dados = json.readTree(texto);
                ocultarSigilos(dados);
                texto = dados.toString();
            } catch (JsonProcessingException erro) {
                return "[JSON inválido ou incompleto]";
            }
        }
        texto = TEXTO_SIGILOSO.matcher(texto).replaceAll("[oculto]");
        return texto.length() <= LIMITE ? texto : texto.substring(0, LIMITE) + "\n[conteúdo truncado]";
    }

    private static void ocultarSigilos(JsonNode dados) {
        if (dados instanceof ObjectNode objeto) {
            objeto.fields().forEachRemaining(campo -> {
                String chave = campo.getKey().toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
                if (SIGILOS.contains(chave)) campo.setValue(objeto.textNode("[oculto]"));
                else ocultarSigilos(campo.getValue());
            });
        } else if (dados.isArray()) {
            dados.forEach(IntegracaoLogs::ocultarSigilos);
        }
    }
}
