package mini.system.wms.repository;

import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.orm.panache.PanacheRepository;
import mini.system.wms.entity.UnidadeMedida;

/**
 * Repositório de unidades de medida.
 */
@ApplicationScoped
public class UnidadeMedidaRepository implements PanacheRepository<UnidadeMedida> {

    /**
     * Busca uma unidade de medida pela sigla (única).
     */
    public Optional<UnidadeMedida> findBySigla(String sigla) {
        return find("sigla", sigla).firstResultOptional();
    }
}
