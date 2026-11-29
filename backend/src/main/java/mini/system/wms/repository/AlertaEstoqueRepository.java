package mini.system.wms.repository;

import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.orm.panache.PanacheRepository;
import mini.system.wms.entity.AlertaEstoque;

/**
 * Repositório de alertas de estoque.
 */
@ApplicationScoped
public class AlertaEstoqueRepository implements PanacheRepository<AlertaEstoque> {

    /**
     * Lista os alertas ainda não lidos, mais recentes primeiro.
     */
    public List<AlertaEstoque> findUnread() {
        return list("lido = false order by dataHora desc");
    }
}
