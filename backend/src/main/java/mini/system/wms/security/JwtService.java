package mini.system.wms.security;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import com.auth0.jwt.JWT;
import com.auth0.jwt.JWTCreator;
import com.auth0.jwt.JWTVerifier;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.JWTVerificationException;
import com.auth0.jwt.interfaces.Claim;
import com.auth0.jwt.interfaces.DecodedJWT;
import jakarta.enterprise.context.ApplicationScoped;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import mini.system.wms.entity.Usuario;
import mini.system.wms.entity.enums.PerfilUsuario;
import mini.system.wms.exception.AutenticacaoException;

/**
 * Emite e valida tokens JWT assinados com HMAC-SHA256. O segredo vem de
 * {@code WMS_JWT_SECRET} (minimo 32 caracteres); sem ele a aplicacao nao sobe.
 */
@ApplicationScoped
public class JwtService {

    private static final String EMISSOR = "aurax-wms";
    private static final String CLAIM_PERFIL = "perfil";
    private static final String CLAIM_ARMAZEM = "armazemId";
    private static final String CLAIM_VERSAO = "versaoCredencial";
    private static final String CLAIM_MFA = "mfa";

    private final Algorithm algoritmo;
    private final JWTVerifier verificador;
    private final Duration validade;

    public JwtService(
            @ConfigProperty(name = "wms.jwt.secret") Optional<String> segredo,
            @ConfigProperty(name = "wms.jwt.expiracao-minutos", defaultValue = "480") long expiracaoMinutos) {
        String valor = segredo.orElse("");
        if (valor.length() < 32) {
            throw new IllegalStateException(
                    "Defina a variavel de ambiente WMS_JWT_SECRET com pelo menos 32 caracteres.");
        }
        this.algoritmo = Algorithm.HMAC256(valor);
        this.verificador = JWT.require(algoritmo).withIssuer(EMISSOR).build();
        this.validade = Duration.ofMinutes(expiracaoMinutos);
    }

    /** Token emitido e o instante em que expira. */
    public record TokenEmitido(String token, Instant expiraEm) {
    }

    public TokenEmitido emitir(Usuario usuario) {
        return emitir(usuario, null, validade);
    }

    public TokenEmitido emitirDesafioMfa(Usuario usuario) {
        return emitir(usuario, "desafio", Duration.ofMinutes(5));
    }

    public TokenEmitido emitirMasterVerificado(Usuario usuario) {
        return emitir(usuario, "verificado", validade);
    }

    private TokenEmitido emitir(Usuario usuario, String etapaMfa, Duration duracao) {
        Instant agora = Instant.now();
        Instant expiraEm = agora.plus(duracao);
        JWTCreator.Builder builder = JWT.create()
                .withIssuer(EMISSOR)
                .withSubject(String.valueOf(usuario.id))
                .withClaim(CLAIM_PERFIL, usuario.perfil.name())
                .withClaim(CLAIM_VERSAO, usuario.versaoCredencial)
                .withIssuedAt(agora)
                .withExpiresAt(expiraEm);
        if (usuario.armazem != null) {
            builder.withClaim(CLAIM_ARMAZEM, usuario.armazem.id);
        }
        if (etapaMfa != null) {
            builder.withClaim(CLAIM_MFA, etapaMfa);
        }
        return new TokenEmitido(builder.sign(algoritmo), expiraEm);
    }

    /** Valida assinatura, emissor e expiracao; lanca {@link AutenticacaoException} se invalido. */
    public DadosToken verificar(String token) {
        try {
            DecodedJWT jwt = verificador.verify(token);
            Claim armazem = jwt.getClaim(CLAIM_ARMAZEM);
            Long armazemId = armazem.isMissing() || armazem.isNull() ? null : armazem.asLong();
            Long versao = jwt.getClaim(CLAIM_VERSAO).asLong();
            return new DadosToken(
                    Long.valueOf(jwt.getSubject()),
                    PerfilUsuario.valueOf(jwt.getClaim(CLAIM_PERFIL).asString()),
                    armazemId, versao != null ? versao : 0, jwt.getClaim(CLAIM_MFA).asString());
        } catch (JWTVerificationException | IllegalArgumentException | NullPointerException e) {
            throw new AutenticacaoException("Sessão inválida ou expirada. Faça login novamente.");
        }
    }
}
