package mini.system.wms.security;

import jakarta.enterprise.context.RequestScoped;

import mini.system.wms.exception.AcessoNegadoException;

@RequestScoped
public class ArmazemAutenticado {

    private Long id;

    void definir(Long id) {
        this.id = id;
    }

    long exigirId() {
        if (id == null) {
            throw new AcessoNegadoException("A operação exige um armazém ou uma loja autenticada.");
        }
        return id;
    }
}
