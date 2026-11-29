package mini.system.wms.repository;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.orm.panache.PanacheRepository;
import mini.system.wms.entity.EstrategiaRecebimento;

/**
 * Repositório da estratégia singleton da área RECEBIMENTO.
 */
@ApplicationScoped
public class EstrategiaRecebimentoRepository implements PanacheRepository<EstrategiaRecebimento> {
}
