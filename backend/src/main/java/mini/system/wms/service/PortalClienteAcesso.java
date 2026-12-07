package mini.system.wms.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import mini.system.wms.exception.AcessoNegadoException;
import mini.system.wms.exception.AutenticacaoException;
import mini.system.wms.security.ArmazemAutenticado;
import mini.system.wms.security.RotaUnidade;

@ApplicationScoped
public class PortalClienteAcesso {
    public record Acesso(long unidade, long cliente, String nome) {}
    public record Link(String caminho, Instant expiraEm) {}
    public record Situacao(Instant expiraEm) {}
    private final EntityManager em;
    private final RotaUnidade rota;
    private final ArmazemAutenticado autenticado;
    private final DadosMestresService dadosMestres;
    private final SecureRandom aleatorio = new SecureRandom();

    public PortalClienteAcesso(EntityManager em, RotaUnidade rota, ArmazemAutenticado autenticado, DadosMestresService dadosMestres) {
        this.em = em;
        this.rota = rota;
        this.autenticado = autenticado;
        this.dadosMestres = dadosMestres;
    }

    public Situacao situacao(long cliente) {
        var ator = supervisor();
        Object valor = em.createNativeQuery("""
                select expira_em from portal_cliente_acesso
                where armazem_id = :unidade and cliente_id = :cliente and expira_em > current_timestamp
                """).setParameter("unidade", ator.armazem.id).setParameter("cliente", cliente).getSingleResultOrNull();
        if (valor instanceof OffsetDateTime data) valor = data.toInstant();
        if (valor instanceof java.sql.Timestamp data) valor = data.toInstant();
        return new Situacao((Instant) valor);
    }

    public Link emitir(long cliente) {
        var ator = supervisor();
        dadosMestres.nomeAtivo(cliente, DadosMestresService.Papel.CLIENTE);
        byte[] bytes = new byte[32];
        aleatorio.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        var expira = Instant.now().plus(30, ChronoUnit.DAYS);
        em.createNativeQuery("""
                insert into portal_cliente_acesso (armazem_id, cliente_id, assinatura, expira_em)
                values (:unidade, :cliente, :assinatura, :expira)
                on conflict (armazem_id, cliente_id) do update set assinatura = excluded.assinatura, expira_em = excluded.expira_em
                """).setParameter("unidade", ator.armazem.id).setParameter("cliente", cliente)
                .setParameter("assinatura", hash(token)).setParameter("expira", expira).executeUpdate();
        return new Link("/" + ator.armazem.slug + "/portal-cliente#" + token, expira);
    }

    public void revogar(long cliente) {
        var ator = supervisor();
        em.createNativeQuery("delete from portal_cliente_acesso where armazem_id = :unidade and cliente_id = :cliente")
                .setParameter("unidade", ator.armazem.id).setParameter("cliente", cliente).executeUpdate();
    }

    public Acesso exigir(String autorizacao) {
        if (rota.slug() == null || autorizacao == null || !autorizacao.matches("Bearer [A-Za-z0-9_-]{43}")) throw invalido();
        var unidade = (Number) em.createNativeQuery("select id from armazem where slug = :slug and status = 'ATIVO'")
                .setParameter("slug", rota.slug()).getSingleResultOrNull();
        if (unidade == null) throw invalido();
        em.createNativeQuery("select public.wms_definir_unidade(:unidade)").setParameter("unidade", unidade.longValue()).getSingleResult();
        var registro = (Object[]) em.createNativeQuery("""
                select a.cliente_id, e.nome from portal_cliente_acesso a join entidade_mestre e
                    on e.armazem_id = a.armazem_id and e.id = a.cliente_id
                where a.armazem_id = :unidade and a.assinatura = :token and a.expira_em > current_timestamp
                    and e.ativo and (e.papeis & 1) <> 0
                """).setParameter("unidade", unidade.longValue()).setParameter("token", hash(autorizacao.substring(7)))
                .getSingleResultOrNull();
        if (registro == null) throw invalido();
        return new Acesso(unidade.longValue(), ((Number) registro[0]).longValue(), (String) registro[1]);
    }

    private mini.system.wms.entity.Usuario supervisor() {
        if (!autenticado.ehSupervisor()) throw new AcessoNegadoException("Somente o supervisor titular gerencia o acesso do cliente.");
        return autenticado.exigirUsuario();
    }

    private static AutenticacaoException invalido() { return new AutenticacaoException("Link do portal inválido, expirado ou revogado."); }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException erro) {
            throw new IllegalStateException(erro);
        }
    }
}
