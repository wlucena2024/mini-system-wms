package mini.system.wms.integracao;

import jakarta.enterprise.context.RequestScoped;

import mini.system.wms.exception.AcessoNegadoException;
import mini.system.wms.integracao.IntegracaoTipos.Escopo;

@RequestScoped
public class IntegracaoRequisicao {
    private IntegracaoCredenciais.Acesso acesso;
    private long inicio;
    private String payload;
    private String evento;

    public void iniciar(IntegracaoCredenciais.Acesso acesso) {
        this.acesso = acesso;
        inicio = System.nanoTime();
    }

    public void registrar(String evento, String payload, Escopo escopo) {
        this.evento = evento;
        this.payload = payload;
        if (acesso == null || !acesso.escopos().contains(escopo)) {
            throw new AcessoNegadoException("A credencial de integração não possui o escopo " + escopo + ".");
        }
    }

    public IntegracaoCredenciais.Acesso acesso() { return acesso; }
    public long inicio() { return inicio; }
    public String payload() { return payload; }
    public String evento() { return evento; }
}
