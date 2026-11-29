package mini.system.wms.security;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.Locale;
import java.util.Optional;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import jakarta.enterprise.context.ApplicationScoped;

import org.eclipse.microprofile.config.inject.ConfigProperty;

@ApplicationScoped
public class Totp {
    private static final String BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final int NONCE_BYTES = 12;
    private final SecureRandom random = new SecureRandom();
    private final SecretKeySpec chave;

    public Totp(@ConfigProperty(name = "wms.mfa.key") Optional<String> chaveMfa,
            @ConfigProperty(name = "wms.jwt.secret") Optional<String> chaveJwt) {
        String origem = chaveMfa.orElseGet(() -> chaveJwt.orElse(""));
        if (origem.length() < 32) throw new IllegalStateException("A chave do segundo fator deve ter ao menos 32 caracteres.");
        chave = new SecretKeySpec(digest("pontewms/mfa/v1:" + origem), "AES");
    }

    public byte[] aleatorio(int tamanho) {
        byte[] bytes = new byte[tamanho];
        random.nextBytes(bytes);
        return bytes;
    }

    public String cifrar(byte[] segredo) {
        try {
            byte[] nonce = aleatorio(NONCE_BYTES);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, chave, new GCMParameterSpec(128, nonce));
            byte[] cifrado = cipher.doFinal(segredo);
            return Base64.getEncoder().encodeToString(ByteBuffer.allocate(nonce.length + cifrado.length)
                    .put(nonce).put(cifrado).array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Falha ao proteger a chave do segundo fator.", e);
        }
    }

    public byte[] decifrar(String valor) {
        try {
            byte[] total = Base64.getDecoder().decode(valor);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, chave, new GCMParameterSpec(128, Arrays.copyOf(total, NONCE_BYTES)));
            return cipher.doFinal(total, NONCE_BYTES, total.length - NONCE_BYTES);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("A chave do segundo fator não pôde ser lida.", e);
        }
    }

    public static String base32(byte[] bytes) {
        StringBuilder resultado = new StringBuilder();
        int bits = 0;
        int acumulador = 0;
        for (byte valor : bytes) {
            acumulador = (acumulador << 8) | (valor & 255);
            bits += 8;
            while (bits >= 5) {
                bits -= 5;
                resultado.append(BASE32.charAt((acumulador >> bits) & 31));
            }
        }
        if (bits != 0) resultado.append(BASE32.charAt((acumulador << (5 - bits)) & 31));
        return resultado.toString();
    }

    public static Long validar(byte[] segredo, String codigo, long segundo, Long ultimoPasso) {
        long passo = segundo / 30;
        for (long candidato = passo - 1; candidato <= passo + 1; candidato++) {
            if ((ultimoPasso == null || candidato > ultimoPasso)
                    && MessageDigest.isEqual(codigo.getBytes(StandardCharsets.US_ASCII),
                            codigo(segredo, candidato).getBytes(StandardCharsets.US_ASCII))) {
                return candidato;
            }
        }
        return null;
    }

    static String codigo(byte[] segredo, long passo) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(segredo, "HmacSHA1"));
            byte[] hash = mac.doFinal(ByteBuffer.allocate(Long.BYTES).putLong(passo).array());
            int posicao = hash[hash.length - 1] & 15;
            int inteiro = ByteBuffer.wrap(hash, posicao, Integer.BYTES).getInt() & Integer.MAX_VALUE;
            return String.format(Locale.ROOT, "%06d", inteiro % 1_000_000);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Falha ao calcular o segundo fator.", e);
        }
    }

    public static String hashRecuperacao(String codigo) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest(codigo));
    }

    private static byte[] digest(String valor) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(valor.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("SHA-256 indisponível.", e);
        }
    }
}
