package mini.system.wms.repository;

import java.util.Map;
import java.util.stream.Collectors;

import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.Tuple;
import mini.system.wms.entity.LeituraSaida;
import mini.system.wms.entity.enums.EtapaSaida;

@ApplicationScoped
public class LeituraSaidaRepository implements PanacheRepository<LeituraSaida> {
    public Map<Long, Long> quantidades(Long pedidoId, EtapaSaida etapa) {
        return getEntityManager().createQuery("""
                select l.produto.id, sum(l.quantidade) from LeituraSaida l
                where l.pedido.id = :pedido and l.etapa = :etapa group by l.produto.id
                """, Tuple.class)
                .setParameter("pedido", pedidoId)
                .setParameter("etapa", etapa)
                .getResultList().stream()
                .collect(Collectors.toMap(linha -> linha.get(0, Long.class), linha -> linha.get(1, Long.class)));
    }
}
