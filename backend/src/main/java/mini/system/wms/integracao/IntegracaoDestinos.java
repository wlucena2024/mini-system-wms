package mini.system.wms.integracao;

import static mini.system.wms.integracao.IntegracaoTipos.*;

import java.net.URI;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;

import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.EntityNotFoundException;

@ApplicationScoped
public class IntegracaoDestinos {
    private static final String COLUNAS = """
            id, nome, url, metodo, content_type, autenticacao, usuario, segredo, eventos, ativo
            """;
    private static final Pattern CONTENT_TYPE = Pattern.compile(
            "application/(?:json|[a-z0-9._+\\-]+\\+json|x-www-form-urlencoded)(?:; *charset=utf-8)?");
    private final EntityManager em;
    private final IntegracaoSegredo segredo;

    public IntegracaoDestinos(EntityManager em, IntegracaoSegredo segredo) {
        this.em = em;
        this.segredo = segredo;
    }

    public List<Destino> listar() {
        List<?> linhas = em.createNativeQuery("select " + COLUNAS + """
                from public.integracao_destino where excluido_em is null order by nome, id
                """).getResultList();
        return linhas.stream().map(Object[].class::cast).map(IntegracaoDestinos::montar).toList();
    }

    public Destino salvar(Long id, EditarDestino dados) {
        URI uri = IntegracaoEndereco.validar(dados.url());
        String tipo = dados.contentType().strip().toLowerCase(Locale.ROOT);
        if (!CONTENT_TYPE.matcher(tipo).matches()) {
            throw new BusinessException("Use application/json, application/*+json ou application/x-www-form-urlencoded.");
        }
        var anterior = id == null ? null : (Object[]) em.createNativeQuery(
                "select " + COLUNAS + " from public.integracao_destino where id = ?1 and excluido_em is null for update")
                .setParameter(1, id).getSingleResultOrNull();
        if (id != null && anterior == null) throw new EntityNotFoundException("Destino de integração não encontrado.");
        String nome = dados.nome().strip();
        Number duplicados = (Number) em.createNativeQuery("""
                select count(*) from public.integracao_destino
                where nome = ?1 and id <> ?2 and excluido_em is null
                """).setParameter(1, nome).setParameter(2, id == null ? 0L : id).getSingleResult();
        if (duplicados.longValue() > 0) throw new ConflictException("Já existe uma integração com este nome.");

        String usuario = null;
        String protegido = null;
        Autenticacao auth = dados.autenticacao();
        if (auth == Autenticacao.BASIC) {
            usuario = dados.usuario() == null ? "" : dados.usuario().strip();
            if (usuario.isBlank() || usuario.contains(":") || usuario.chars().anyMatch(Character::isISOControl)) {
                throw new BusinessException("Informe um usuário Basic válido.");
            }
        }
        if (auth != Autenticacao.NENHUMA) {
            if (dados.segredo() != null && !dados.segredo().isBlank()) {
                if (dados.segredo().chars().anyMatch(Character::isISOControl)
                        || (auth == Autenticacao.BEARER && !dados.segredo().matches("[A-Za-z0-9._~+/-]+=*"))) {
                    throw new BusinessException("A credencial de saída contém caracteres inválidos.");
                }
                protegido = segredo.cifrar(dados.segredo());
            } else if (anterior != null && auth.name().equals(anterior[5])
                    && uri.getHost().equalsIgnoreCase(URI.create((String) anterior[2]).getHost())) {
                protegido = (String) anterior[7];
            }
            if (protegido == null) throw new BusinessException("Informe a senha Basic ou o token Bearer deste destino.");
        }

        String sql = id == null ? """
                insert into public.integracao_destino (nome, url, metodo, content_type, autenticacao, usuario, segredo, eventos, ativo)
                values (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9)
                """ : """
                update public.integracao_destino set nome = ?1, url = ?2, metodo = ?3, content_type = ?4,
                    autenticacao = ?5, usuario = ?6, segredo = ?7, eventos = ?8, ativo = ?9, versao = versao + 1
                where id = ?10
                """;
        var gravacao = em.createNativeQuery(sql + " returning " + COLUNAS)
                .setParameter(1, nome).setParameter(2, uri.toASCIIString()).setParameter(3, dados.metodo().name())
                .setParameter(4, tipo).setParameter(5, auth.name()).setParameter(6, usuario).setParameter(7, protegido)
                .setParameter(8, dados.eventos().stream().map(Enum::name).sorted().collect(Collectors.joining(",")))
                .setParameter(9, dados.ativo());
        if (id != null) gravacao.setParameter(10, id);
        return montar((Object[]) gravacao.getSingleResult());
    }

    public void excluir(long id) {
        int alterados = em.createNativeQuery("""
                update public.integracao_destino
                set excluido_em = now(), ativo = false, usuario = null, segredo = null, versao = versao + 1
                where id = ?1 and excluido_em is null
                """).setParameter(1, id).executeUpdate();
        if (alterados == 0) {
            if (em.createNativeQuery("select id from public.integracao_destino where id = ?1")
                    .setParameter(1, id).getSingleResultOrNull() == null) {
                throw new EntityNotFoundException("Destino de integração não encontrado.");
            }
            return;
        }
        em.createNativeQuery("""
                update public.integracao_entrega set estado = 'CANCELADA'
                where destino_id = ?1 and estado = 'PENDENTE'
                """).setParameter(1, id).executeUpdate();
    }

    private static Destino montar(Object[] dados) {
        Set<Evento> eventos = Arrays.stream(((String) dados[8]).split(",")).map(Evento::valueOf)
                .collect(Collectors.toUnmodifiableSet());
        return new Destino(IntegracaoSql.longo(dados[0]), (String) dados[1], (String) dados[2],
                Metodo.valueOf((String) dados[3]), (String) dados[4], Autenticacao.valueOf((String) dados[5]),
                (String) dados[6], dados[7] != null, eventos, (Boolean) dados[9]);
    }
}
