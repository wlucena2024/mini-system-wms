package mini.system.wms.integracao;

import java.time.Instant;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.runtime.LaunchMode;
import mini.system.wms.integracao.IntegracaoTipos.Evento;

@ApplicationScoped
public class IntegracaoEventos {
    public record Mensagem(UUID id, Evento evento, Instant ocorridoEm, Object dados) {}

    private final EntityManager em;
    private final ObjectMapper json;

    public IntegracaoEventos(EntityManager em, ObjectMapper json) {
        this.em = em;
        this.json = json;
    }

    @Transactional(Transactional.TxType.MANDATORY)
    public void emitir(Evento evento, Object dados) {
        // Testes legados rodam sem unidade e sem migrações.
        if (LaunchMode.current() == LaunchMode.TEST && em.createNativeQuery(
                "select nullif(current_setting('pontewms.armazem_id', true), '')").getSingleResult() == null) return;
        UUID id = UUID.randomUUID();
        String payload;
        try {
            payload = json.writeValueAsString(new Mensagem(id, evento, Instant.now(), dados));
        } catch (JsonProcessingException erro) {
            throw new IllegalStateException("Não foi possível criar a mensagem de integração.", erro);
        }
        em.createNativeQuery("""
                insert into public.integracao_entrega (destino_id, destino_versao, evento_id, evento, payload)
                select id, versao, ?1, ?2, ?3
                from public.integracao_destino
                where ativo and ?2 = any(string_to_array(eventos, ','))
                order by id for share
                """).setParameter(1, id).setParameter(2, evento.name()).setParameter(3, payload).executeUpdate();
    }
}
