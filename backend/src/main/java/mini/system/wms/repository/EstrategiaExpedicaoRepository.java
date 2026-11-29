package mini.system.wms.repository;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.orm.panache.PanacheRepository;
import mini.system.wms.entity.EstrategiaExpedicao;

/**
 * Repositório da estratégia singleton da área EXPEDICAO.
 */
@ApplicationScoped
public class EstrategiaExpedicaoRepository implements PanacheRepository<EstrategiaExpedicao> {
}
