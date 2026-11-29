package mini.system.wms.repository;

import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;
import mini.system.wms.entity.ProdutoEmbalagem;

@ApplicationScoped
public class ProdutoEmbalagemRepository implements PanacheRepository<ProdutoEmbalagem> {
}
