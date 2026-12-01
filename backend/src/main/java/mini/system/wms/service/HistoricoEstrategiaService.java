package mini.system.wms.service;

import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import mini.system.wms.entity.enums.AreaEstrategia;

@ApplicationScoped
public class HistoricoEstrategiaService {
    public record Alteracao(long id, String area, String ator, String quando, JsonNode anterior, JsonNode atual) {}

    private final EntityManager em;
    private final ObjectMapper json;

    public HistoricoEstrategiaService(EntityManager em, ObjectMapper json) {
        this.em = em;
        this.json = json;
    }

    public void bloquearAlteracao() {
        em.createNativeQuery("""
                select 1 from pg_advisory_xact_lock(hashtextextended(
                    'pontewms:estrategia:' || coalesce(nullif(current_setting('pontewms.armazem_id', true), ''), 'teste'), 0))
                """).getSingleResult();
    }

    public void registrar(AreaEstrategia area, String ator, Object anterior, Object atual) {
        JsonNode antes = json.valueToTree(anterior);
        JsonNode depois = json.valueToTree(atual);
        if (antes.equals(depois)) return;

        em.createNativeQuery("""
                insert into public.historico_estrategia (area, ator, anterior, atual)
                values (?1, ?2, cast(?3 as jsonb), cast(?4 as jsonb))
                """).setParameter(1, area.name()).setParameter(2, ator)
                .setParameter(3, antes.toString()).setParameter(4, depois.toString()).executeUpdate();
    }

    public List<Alteracao> recentes() {
        List<?> linhas = em.createNativeQuery("""
                select id, area, ator, to_char(alterado_em at time zone 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.MS"Z"'),
                    cast(anterior as text), cast(atual as text)
                from public.historico_estrategia order by id desc
                """, Object[].class).setMaxResults(50).getResultList();
        return linhas.stream().map(Object[].class::cast)
                .map(linha -> new Alteracao(((Number) linha[0]).longValue(), (String) linha[1], (String) linha[2],
                        (String) linha[3], ler((String) linha[4]), ler((String) linha[5]))).toList();
    }

    private JsonNode ler(String valor) {
        try {
            return json.readTree(valor);
        } catch (JsonProcessingException erro) {
            throw new IllegalStateException("O histórico contém uma configuração inválida.", erro);
        }
    }
}
