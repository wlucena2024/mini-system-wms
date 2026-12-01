package mini.system.wms.integracao;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Optional;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;

@ApplicationScoped
public class IntegracaoSegredo {
    private static final int NONCE = 12;
    private final SecureRandom aleatorio = new SecureRandom();
    private final SecretKeySpec chave;

    public IntegracaoSegredo(@ConfigProperty(name = "wms.integracao.key") Optional<String> configurada,
            @ConfigProperty(name = "wms.jwt.secret") Optional<String> chaveAplicacao) throws GeneralSecurityException {
        String material = configurada.orElseGet(() -> chaveAplicacao.orElse(""));
        if (material.length() < 32) throw new IllegalStateException("A chave de integrações exige 32 caracteres.");
        chave = new SecretKeySpec(MessageDigest.getInstance("SHA-256")
                .digest(("pontewms/integracao/segredo/v1:" + material).getBytes(UTF_8)), "AES");
    }

    public String cifrar(String valor) {
        try {
            byte[] nonce = new byte[NONCE];
            aleatorio.nextBytes(nonce);
            var cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, chave, new GCMParameterSpec(128, nonce));
            byte[] protegido = cipher.doFinal(valor.getBytes(UTF_8));
            return Base64.getEncoder().encodeToString(ByteBuffer.allocate(NONCE + protegido.length)
                    .put(nonce).put(protegido).array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Não foi possível proteger a credencial de saída.", e);
        }
    }

    public String decifrar(String valor) {
        if (valor == null) return null;
        try {
            ByteBuffer protegido = ByteBuffer.wrap(Base64.getDecoder().decode(valor));
            byte[] nonce = new byte[NONCE];
            protegido.get(nonce);
            byte[] dados = new byte[protegido.remaining()];
            protegido.get(dados);
            var cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, chave, new GCMParameterSpec(128, nonce));
            return new String(cipher.doFinal(dados), UTF_8);
        } catch (GeneralSecurityException | RuntimeException e) {
            throw new IllegalStateException("Não foi possível ler a credencial de saída.", e);
        }
    }
}
