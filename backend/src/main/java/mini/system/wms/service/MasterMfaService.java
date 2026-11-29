package mini.system.wms.service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import mini.system.wms.api.dto.auth.LoginResponse;
import mini.system.wms.api.dto.auth.UsuarioLogadoResponse;
import mini.system.wms.entity.MasterMfa;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.security.JwtService;
import mini.system.wms.security.Totp;

@ApplicationScoped
public class MasterMfaService {
    public record Configuracao(String chaveManual) {}
    public record Confirmacao(LoginResponse sessao, List<String> codigosRecuperacao) {}

    private final AuthService auth;
    private final EntityManager em;
    private final JwtService jwt;
    private final Totp totp;

    public MasterMfaService(AuthService auth, EntityManager em, JwtService jwt, Totp totp) {
        this.auth = auth;
        this.em = em;
        this.jwt = jwt;
        this.totp = totp;
    }

    @Transactional
    public Configuracao preparar(String authorization) {
        var usuario = auth.bloquearMasterDoDesafio(authorization);
        var configuracao = em.find(MasterMfa.class, usuario.id);
        if (configuracao == null) {
            configuracao = new MasterMfa();
            configuracao.usuarioId = usuario.id;
            configuracao.segredoCifrado = totp.cifrar(totp.aleatorio(20));
            em.persist(configuracao);
        }
        return new Configuracao(configuracao.ultimoPasso == null
                ? Totp.base32(totp.decifrar(configuracao.segredoCifrado)) : null);
    }

    @Transactional(dontRollbackOn = BusinessException.class)
    public Confirmacao confirmar(String authorization, String entrada) {
        var usuario = auth.bloquearMasterDoDesafio(authorization);
        var configuracao = em.find(MasterMfa.class, usuario.id);
        if (configuracao == null) throw new BusinessException("Prepare o aplicativo autenticador antes de confirmar.");
        Instant agora = Instant.now();
        if (configuracao.tentarApos != null && configuracao.tentarApos.isAfter(agora)) {
            throw new BusinessException("Muitas tentativas. Aguarde alguns minutos e inicie um novo acesso.");
        }

        String codigo = entrada.trim();
        boolean primeiraVez = configuracao.ultimoPasso == null;
        Long passo = codigo.matches("[0-9]{6}")
                ? Totp.validar(totp.decifrar(configuracao.segredoCifrado), codigo, agora.getEpochSecond(), configuracao.ultimoPasso)
                : null;
        if (passo == null && (primeiraVez || !consumirRecuperacao(configuracao, codigo))) {
            if (++configuracao.falhas >= 5) {
                configuracao.falhas = 0;
                configuracao.tentarApos = agora.plusSeconds(300);
                throw new BusinessException("Muitas tentativas. Aguarde 5 minutos para tentar novamente.");
            }
            throw new BusinessException("Código inválido ou já usado. Confira o código e tente novamente.");
        }

        if (passo != null) configuracao.ultimoPasso = passo;
        configuracao.falhas = 0;
        configuracao.tentarApos = null;
        List<String> recuperacao = primeiraVez ? gerarRecuperacao(configuracao) : List.of();
        if (primeiraVez) usuario.versaoCredencial++;
        usuario.ultimoLoginEm = LocalDateTime.now();
        var token = jwt.emitirMasterVerificado(usuario);
        return new Confirmacao(new LoginResponse(token.token(), token.expiraEm().toString(), UsuarioLogadoResponse.from(usuario)), recuperacao);
    }

    private List<String> gerarRecuperacao(MasterMfa configuracao) {
        List<String> codigos = new ArrayList<>();
        List<String> hashes = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            String codigo = HexFormat.of().withUpperCase().formatHex(totp.aleatorio(8));
            hashes.add(Totp.hashRecuperacao(codigo));
            codigos.add(codigo.substring(0, 4) + "-" + codigo.substring(4, 8) + "-" + codigo.substring(8, 12) + "-" + codigo.substring(12));
        }
        configuracao.recuperacaoHashes = String.join(",", hashes);
        return codigos;
    }

    private boolean consumirRecuperacao(MasterMfa configuracao, String codigo) {
        String normalizado = codigo.replace("-", "").toUpperCase(Locale.ROOT);
        if (!normalizado.matches("[0-9A-F]{16}") || configuracao.recuperacaoHashes == null) return false;
        var hashes = new ArrayList<>(Arrays.asList(configuracao.recuperacaoHashes.split(",")));
        if (!hashes.remove(Totp.hashRecuperacao(normalizado))) return false;
        configuracao.recuperacaoHashes = String.join(",", hashes);
        return true;
    }
}
