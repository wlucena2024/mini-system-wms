package mini.system.wms.security;

import jakarta.enterprise.context.RequestScoped;

import mini.system.wms.entity.Usuario;
import mini.system.wms.exception.AcessoNegadoException;

@RequestScoped
public class AdministradorAutenticado {
    private Usuario usuario;

    void definir(Usuario usuario) {
        this.usuario = usuario;
    }

    public Usuario exigir() {
        if (usuario == null) {
            throw new AcessoNegadoException("Acesso restrito ao administrador geral.");
        }
        return usuario;
    }
}
