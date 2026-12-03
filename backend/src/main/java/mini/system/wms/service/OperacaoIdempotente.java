package mini.system.wms.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import java.util.function.Supplier;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;

import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.ConflictException;

/** A chave e seu resultado são gravados na mesma transação da mudança de estoque. */
@ApplicationScoped
public class OperacaoIdempotente {
    private final EntityManager em;
    private final ObjectMapper json;

    public OperacaoIdempotente(EntityManager em, ObjectMapper json) {
        this.em = em;
        this.json = json;
    }

    public <T> Object executar(UUID chave, Object dados, Supplier<T> operacao) {
        if (chave == null) return operacao.get();

        String assinatura = resumo(serializar(dados));
        int criada = em.createNativeQuery("""
                insert into public.operacao_idempotente (chave, assinatura)
                values (?1, ?2) on conflict (armazem_id, chave) do nothing
                """).setParameter(1, chave).setParameter(2, assinatura).executeUpdate();
        if (criada == 0) {
            Object[] registro = (Object[]) em.createNativeQuery("""
                    select assinatura, resultado from public.operacao_idempotente where chave = ?1
                    """).setParameter(1, chave).getSingleResult();
            if (!assinatura.equals(registro[0])) {
                throw new ConflictException("A chave já foi usada para outros dados.");
            }
            try {
                return json.readTree((String) registro[1]);
            } catch (JsonProcessingException e) {
                throw new IllegalStateException("Resultado da operação ilegível.", e);
            }
        }

        T resultado = operacao.get();
        em.createNativeQuery("update public.operacao_idempotente set resultado = ?2 where chave = ?1")
                .setParameter(1, chave).setParameter(2, serializar(resultado)).executeUpdate();
        return resultado;
    }

    public JsonNode executarComResposta(UUID chave, Object dados, Supplier<?> operacao) {
        Object resultado = executar(chave, dados, operacao);
        return resultado instanceof JsonNode no ? no : json.valueToTree(resultado);
    }

    private String serializar(Object dados) {
        try {
            return json.writeValueAsString(dados);
        } catch (JsonProcessingException e) {
            throw new BusinessException("Não foi possível armazenar os dados da operação.");
        }
    }

    private static String resumo(String dados) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(dados.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
