package mini.system.wms.repository;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.orm.panache.PanacheRepository;
import mini.system.wms.entity.EstrategiaEstoque;

/**
 * Repositório da estratégia singleton da área ESTOQUE.
 */
@ApplicationScoped
public class EstrategiaEstoqueRepository implements PanacheRepository<EstrategiaEstoque> {
}
