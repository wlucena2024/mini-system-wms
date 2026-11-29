package mini.system.wms.repository;

import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.orm.panache.PanacheRepository;
import mini.system.wms.entity.Expedicao;

/**
 * Repositório de expedições.
 */
@ApplicationScoped
public class ExpedicaoRepository implements PanacheRepository<Expedicao> {

    /**
     * Busca a expedição vinculada a um pedido (no máximo uma — FK único).
     */
    public Optional<Expedicao> findByPedidoId(Long pedidoId) {
        return find("pedido.id", pedidoId).firstResultOptional();
    }
}
