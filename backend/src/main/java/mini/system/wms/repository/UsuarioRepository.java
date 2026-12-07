package mini.system.wms.repository;

import java.util.Optional;

import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.LockModeType;

import mini.system.wms.entity.Usuario;
import mini.system.wms.entity.enums.PerfilUsuario;

@ApplicationScoped
public class UsuarioRepository implements PanacheRepository<Usuario> {

    public Optional<Usuario> findByLogin(String login) {
        return find("login", login).firstResultOptional();
    }

    public boolean existeMaster() {
        return count("perfil", PerfilUsuario.MASTER) > 0;
    }

    public long contarPorArmazem(Long armazemId) {
        return count("armazem.id", armazemId);
    }

    public long contarLicencasOcupadas(Long armazemId) {
        return count("armazem.id = ?1 and ativo = true", armazemId);
    }

    public Optional<Usuario> findSupervisor(Long armazemId) {
        return findSupervisor(armazemId, LockModeType.NONE);
    }

    public Optional<Usuario> findSupervisor(Long armazemId, LockModeType lockMode) {
        return find("armazem.id = ?1 and perfil = ?2 order by id", armazemId, PerfilUsuario.SUPERVISOR)
                .withLock(lockMode)
                .firstResultOptional();
    }

    public long excluirPorArmazem(Long armazemId) {
        return delete("armazem.id", armazemId);
    }
}
