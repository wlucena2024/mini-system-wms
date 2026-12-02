package mini.system.wms.security;

import jakarta.enterprise.context.RequestScoped;

import mini.system.wms.entity.Usuario;
import mini.system.wms.entity.enums.TipoArmazem;
import mini.system.wms.exception.AcessoNegadoException;

@RequestScoped
public class ArmazemAutenticado {

    private Usuario usuario;

    void definir(Usuario usuario) {
        this.usuario = usuario;
    }

    long exigirId() {
        return exigirUsuario().armazem.id;
    }

    public Usuario exigirUsuario() {
        if (usuario == null || usuario.armazem == null) {
            throw new AcessoNegadoException("A operação exige um armazém ou uma loja autenticada.");
        }
        return usuario;
    }

    public boolean ehArmazem() {
        return usuario != null && usuario.armazem != null && usuario.armazem.tipo == TipoArmazem.ARMAZEM;
    }

    public boolean ehSupervisor() {
        return usuario != null && usuario.perfil == mini.system.wms.entity.enums.PerfilUsuario.SUPERVISOR;
    }

    public Long usuarioIdOuNulo() {
        return usuario == null ? null : usuario.id;
    }
}
