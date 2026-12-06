package mini.system.wms.integracao;

import static java.nio.charset.StandardCharsets.US_ASCII;
import static mini.system.wms.integracao.IntegracaoTipos.*;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.NotAuthorizedException;

import mini.system.wms.entity.Armazem;
import mini.system.wms.entity.enums.StatusArmazem;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.service.DadosMestresService;

@ApplicationScoped
public class IntegracaoCredenciais {
    public record Acesso(UUID id, String nome, Armazem unidade, Set<Escopo> escopos, Long transportadoraId) {
        public String ator() { return "api:" + id; }
    }

    private static final Pattern TOKEN = Pattern.compile(
            "^Bearer pwms_([1-9][0-9]{0,18})_([a-f0-9-]{36})_[A-Za-z0-9_-]{43}$", Pattern.CASE_INSENSITIVE);
    private final SecureRandom aleatorio = new SecureRandom();
    private final EntityManager em;
    private final DadosMestresService entidades;

    public IntegracaoCredenciais(EntityManager em, DadosMestresService entidades) {
        this.em = em;
        this.entidades = entidades;
    }

    @Transactional
    public Acesso autenticar(String authorization) {
        var partes = TOKEN.matcher(authorization == null ? "" : authorization);
        if (!partes.matches()) throw negado();
        long unidadeId;
        UUID id;
        try {
            unidadeId = Long.parseLong(partes.group(1));
            id = UUID.fromString(partes.group(2));
        } catch (IllegalArgumentException invalido) {
            throw negado();
        }
        em.createNativeQuery("select public.wms_definir_unidade(?1)").setParameter(1, unidadeId).getSingleResult();
        Object[] linha = (Object[]) em.createNativeQuery("""
                select nome, hash, escopos, transportadora_id from public.integracao_chave where id = ?1 and revogado_em is null
                """).setParameter(1, id).getSingleResultOrNull();
        String token = authorization.substring("Bearer ".length());
        if (linha == null || !MessageDigest.isEqual(hash(token).getBytes(US_ASCII), ((String) linha[1]).getBytes(US_ASCII))) {
            throw negado();
        }
        Armazem unidade = em.find(Armazem.class, unidadeId);
        if (unidade == null || unidade.status != StatusArmazem.ATIVO) throw negado();
        return new Acesso(id, (String) linha[0], unidade, escopos((String) linha[2]), transportadora(linha[3]));
    }

    public List<Chave> listar() {
        List<?> linhas = em.createNativeQuery("""
                select id, nome, escopos, criado_em, revogado_em, transportadora_id
                from public.integracao_chave order by criado_em desc, id
                """).getResultList();
        return linhas.stream().map(Object[].class::cast)
                .map(IntegracaoCredenciais::chave).toList();
    }

    public ChaveGerada criar(long unidade, NovaChave dados) {
        validarRastreio(dados);
        UUID id = UUID.randomUUID();
        byte[] bytes = new byte[32];
        aleatorio.nextBytes(bytes);
        String token = "pwms_" + unidade + "_" + id + "_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        String nome = dados.nome().strip();
        Object criado = em.createNativeQuery("""
                insert into public.integracao_chave (id,nome,hash,escopos,transportadora_id)
                values (?1,?2,?3,?4,cast(?5 as bigint))
                returning criado_em
                """).setParameter(1, id).setParameter(2, nome).setParameter(3, hash(token))
                .setParameter(4, serializarEscopos(dados.escopos()))
                .setParameter(5, dados.transportadoraId())
                .getSingleResult();
        return new ChaveGerada(new Chave(id, nome, dados.escopos(), IntegracaoSql.instante(criado), null, dados.transportadoraId()), token);
    }

    public Chave editar(UUID id, NovaChave dados) {
        validarRastreio(dados);
        var anterior = (Object[]) em.createNativeQuery("""
                select transportadora_id,revogado_em from public.integracao_chave where id = ?1 for update
                """).setParameter(1, id).getSingleResultOrNull();
        if (anterior == null) throw new EntityNotFoundException("Credencial de integração não encontrada.");
        if (anterior[1] != null) throw new ConflictException("Credenciais revogadas não podem ser editadas.");
        if (!java.util.Objects.equals(transportadora(anterior[0]), dados.transportadoraId())) {
            throw new ConflictException("Crie uma credencial para a nova transportadora e revogue a anterior.");
        }
        var linha = (Object[]) em.createNativeQuery("""
                update public.integracao_chave set nome = ?2, escopos = ?3
                where id = ?1 and revogado_em is null
                returning id, nome, escopos, criado_em, revogado_em, transportadora_id
                """).setParameter(1, id).setParameter(2, dados.nome().strip())
                .setParameter(3, serializarEscopos(dados.escopos())).getSingleResultOrNull();
        return chave(linha);
    }

    public void revogar(UUID id) {
        int alteradas = em.createNativeQuery("""
                update public.integracao_chave set revogado_em = coalesce(revogado_em, now()) where id = ?1
                """).setParameter(1, id).executeUpdate();
        if (alteradas == 0) throw new EntityNotFoundException("Credencial de integração não encontrada.");
    }

    private static Chave chave(Object[] linha) {
        return new Chave((UUID) linha[0], (String) linha[1], escopos((String) linha[2]),
                IntegracaoSql.instante(linha[3]), IntegracaoSql.instante(linha[4]), transportadora(linha[5]));
    }

    private void validarRastreio(NovaChave dados) {
        if (dados.transportadoraId() == null && !dados.escopos().contains(Escopo.RASTREIO)) return;
        if (dados.transportadoraId() == null || !dados.escopos().equals(Set.of(Escopo.RASTREIO))) {
            throw new BusinessException("Use somente o escopo de rastreio e selecione uma transportadora.");
        }
        entidades.nomeAtivo(dados.transportadoraId(), DadosMestresService.Papel.TRANSPORTADORA);
    }

    private static Long transportadora(Object valor) {
        return valor == null ? null : ((Number) valor).longValue();
    }

    private static String serializarEscopos(Set<Escopo> escopos) {
        return escopos.stream().map(Enum::name).sorted().collect(Collectors.joining(","));
    }

    private static Set<Escopo> escopos(String dados) {
        return Arrays.stream(dados.split(",")).map(Escopo::valueOf).collect(Collectors.toUnmodifiableSet());
    }

    private static NotAuthorizedException negado() {
        return new NotAuthorizedException("Credencial de integração inválida ou revogada.", "Bearer");
    }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(US_ASCII)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
