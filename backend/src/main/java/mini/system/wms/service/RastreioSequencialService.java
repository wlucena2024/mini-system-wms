package mini.system.wms.service;

import java.util.Locale;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.security.ArmazemAutenticado;

@ApplicationScoped
public class RastreioSequencialService {
    private static final long LIMITE = 999_999_999_999L;
    public record Configuracao(boolean automatico, @NotNull @Pattern(regexp = "[A-Za-z][A-Za-z0-9-]{0,15}") String prefixo,
            @Min(1) @Max(LIMITE + 1) long proximo, @Min(1) @Max(12) int digitos) {}
    public record Codigo(String rastreio, String interno) {}

    private final EntityManager em;
    private final ArmazemAutenticado autenticado;

    public RastreioSequencialService(EntityManager em, ArmazemAutenticado autenticado) {
        this.em = em;
        this.autenticado = autenticado;
    }

    public Configuracao consultar() {
        var linha = (Object[]) em.createNativeQuery("""
                select automatico, prefixo, proximo, digitos from estrategia_rastreio where armazem_id = :unidade
                """).setParameter("unidade", unidade()).getSingleResultOrNull();
        return linha == null ? new Configuracao(true, "PW-", 1, 6)
                : new Configuracao((boolean) linha[0], (String) linha[1], ((Number) linha[2]).longValue(), ((Number) linha[3]).intValue());
    }

    public Configuracao salvar(Configuracao nova) {
        bloquear();
        if (nova.proximo() < consultar().proximo()) {
            throw new ConflictException("O próximo número ficou desatualizado ou é menor que a sequência atual.");
        }
        var normalizada = new Configuracao(nova.automatico(), nova.prefixo().toUpperCase(Locale.ROOT), nova.proximo(), nova.digitos());
        gravar(normalizada);
        return normalizada;
    }

    public Codigo paraCarga(String informado) {
        bloquear();
        if (informado != null && !informado.isBlank()) {
            String codigo = informado.strip();
            exigirManual(codigo, 0);
            return new Codigo(codigo, null);
        }
        Configuracao cfg = consultar();
        if (!cfg.automatico()) return new Codigo(null, null);
        for (long numero = cfg.proximo(); numero <= LIMITE; numero++) {
            String codigo = cfg.prefixo() + String.format(Locale.ROOT, "%0" + cfg.digitos() + "d", numero);
            if (em.createNativeQuery("""
                    select 1 from carga_transporte where armazem_id = :unidade
                        and (upper(rastreio) = :codigo or rastreio_interno = :codigo)
                    """).setParameter("unidade", unidade()).setParameter("codigo", codigo).setMaxResults(1).getResultList().isEmpty()) {
                gravar(new Configuracao(true, cfg.prefixo(), numero + 1, cfg.digitos()));
                return new Codigo(codigo, codigo);
            }
        }
        throw new ConflictException("A sequência de rastreio atingiu o limite.");
    }

    public void validarManual(String codigo, long carga) {
        bloquear();
        exigirManual(codigo, carga);
    }

    private void exigirManual(String codigo, long carga) {
        if (!em.createNativeQuery("""
                select 1 from carga_transporte where armazem_id = :unidade and id <> :carga and rastreio_interno = :codigo
                """).setParameter("unidade", unidade()).setParameter("carga", carga)
                .setParameter("codigo", codigo.toUpperCase(Locale.ROOT)).setMaxResults(1).getResultList().isEmpty()) {
            throw new ConflictException("O código já identifica outra carga na sequência do PonteWMS.");
        }
    }

    private void gravar(Configuracao cfg) {
        em.createNativeQuery("""
                insert into estrategia_rastreio (armazem_id, automatico, prefixo, proximo, digitos)
                values (:unidade, :automatico, :prefixo, :proximo, :digitos)
                on conflict (armazem_id) do update set automatico = excluded.automatico, prefixo = excluded.prefixo,
                    proximo = excluded.proximo, digitos = excluded.digitos
                """).setParameter("unidade", unidade()).setParameter("automatico", cfg.automatico())
                .setParameter("prefixo", cfg.prefixo()).setParameter("proximo", cfg.proximo())
                .setParameter("digitos", cfg.digitos()).executeUpdate();
    }

    private void bloquear() {
        em.createNativeQuery("select pg_advisory_xact_lock(hashtextextended(:chave, 0))")
                .setParameter("chave", "pontewms:rastreio:" + unidade()).getSingleResult();
    }

    private long unidade() { return autenticado.exigirUsuario().armazem.id; }
}
