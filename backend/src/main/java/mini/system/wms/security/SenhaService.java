package mini.system.wms.security;

import at.favre.lib.crypto.bcrypt.BCrypt;
import jakarta.enterprise.context.ApplicationScoped;

/** Hash e verificacao de senhas com bcrypt (custo 12). */
@ApplicationScoped
public class SenhaService {

    private static final int CUSTO = 12;

    /** Hash usado para gastar o mesmo tempo quando o login nao existe. */
    private final String hashFalso = gerarHash("senha-inexistente-0123456789");

    public String gerarHash(String senha) {
        return BCrypt.withDefaults().hashToString(CUSTO, senha.toCharArray());
    }

    public boolean confere(String senha, String hash) {
        return BCrypt.verifyer().verify(senha.toCharArray(), hash).verified;
    }

    /** Compara contra um hash falso, para nao revelar por tempo se o login existe. */
    public void gastarTempo(String senha) {
        confere(senha, hashFalso);
    }
}
