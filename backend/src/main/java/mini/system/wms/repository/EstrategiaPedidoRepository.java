package mini.system.wms.repository;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.orm.panache.PanacheRepository;
import mini.system.wms.entity.EstrategiaPedido;

/**
 * Repositório da estratégia singleton da área PEDIDO.
 */
@ApplicationScoped
public class EstrategiaPedidoRepository implements PanacheRepository<EstrategiaPedido> {
}
