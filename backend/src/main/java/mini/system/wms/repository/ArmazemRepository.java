package mini.system.wms.repository;

import java.util.List;
import java.util.Optional;

import io.quarkus.hibernate.orm.panache.PanacheRepository;
import io.quarkus.panache.common.Sort;
import jakarta.enterprise.context.ApplicationScoped;

import mini.system.wms.entity.Armazem;
import mini.system.wms.entity.enums.StatusArmazem;

@ApplicationScoped
public class ArmazemRepository implements PanacheRepository<Armazem> {

    public Optional<Armazem> findByDocumento(String documento) {
        return find("documento", documento).firstResultOptional();
    }

    public List<Armazem> listarOrdenado(StatusArmazem status) {
        Sort ordem = Sort.by("nome");
        if (status == null) {
            return listAll(ordem);
        }
        return list("status", ordem, status);
    }
}
