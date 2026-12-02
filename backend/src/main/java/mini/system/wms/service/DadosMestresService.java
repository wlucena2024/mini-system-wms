package mini.system.wms.service;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.util.Documentos;

@ApplicationScoped
public class DadosMestresService {
    public enum Papel {
        CLIENTE(1), FORNECEDOR(2), TRANSPORTADORA(4);
        final int bit;
        Papel(int bit) { this.bit = bit; }
    }

    public record Cadastro(@NotBlank @Size(max = 120) String nome, @Size(max = 24) String documento,
            @NotEmpty Set<@NotNull Papel> papeis, @Email @Size(max = 160) String email,
            @Size(max = 40) String telefone, @Size(max = 255) String endereco, @NotNull Boolean ativo) {}
    public record Entidade(long id, String nome, String documento, List<Papel> papeis,
            String email, String telefone, String endereco, boolean ativo) {}
    public record Opcao(long id, String nome) {}

    private static final String CAMPOS = "id, nome, documento, papeis, email, telefone, endereco, ativo";
    private final EntityManager em;

    public DadosMestresService(EntityManager em) { this.em = em; }

    @SuppressWarnings("unchecked")
    public List<Entidade> listar(Papel papel, String busca, int pagina) {
        validarPagina(pagina);
        List<Object[]> rows = em.createNativeQuery("select " + CAMPOS + "\n" + """
                 from entidade_mestre where (papeis & :papel) <> 0
                 and (position(lower(:busca) in lower(nome)) > 0 or position(:busca in documento) > 0
                      or (:digitos <> '' and position(:digitos in documento) > 0))
                 order by nome, id
                 """).setParameter("papel", papel == null ? 7 : papel.bit)
                .setParameter("busca", busca == null ? "" : busca.strip())
                .setParameter("digitos", busca == null ? "" : Documentos.apenasDigitos(busca))
                .setFirstResult(pagina * 50).setMaxResults(50).getResultList();
        return rows.stream().map(DadosMestresService::entidade).toList();
    }

    @SuppressWarnings("unchecked")
    public List<Opcao> opcoes(Papel papel, String busca, int pagina) {
        validarPagina(pagina);
        List<Object[]> rows = em.createNativeQuery("""
                select id,nome from entidade_mestre where ativo and (papeis & :papel) <> 0
                and position(lower(:busca) in lower(nome)) > 0 order by nome,id
                """).setParameter("papel", papel.bit).setParameter("busca", busca == null ? "" : busca.strip())
                .setFirstResult(pagina * 50).setMaxResults(50).getResultList();
        return rows.stream().map(r -> new Opcao(numero(r[0]), (String) r[1])).toList();
    }

    public Entidade consultar(long id) {
        return entidade(buscar(id, false));
    }

    public String nomeAtivo(long id, Papel papel) {
        var row = buscar(id, true);
        if (!(boolean) row[7] || (((Number) row[3]).intValue() & papel.bit) == 0) {
            throw new ConflictException("A entidade deve estar ativa e ter o papel " + papel.name().toLowerCase(java.util.Locale.ROOT) + ".");
        }
        return (String) row[1];
    }

    public Entidade salvar(Long id, Cadastro dados) {
        String documento = limpar(dados.documento());
        if (documento != null) {
            documento = Documentos.apenasDigitos(documento);
            if (!Documentos.cpfValido(documento) && !Documentos.cnpjValido(documento)) {
                throw new BusinessException("Informe um CPF ou CNPJ válido.");
            }
        }
        var query = em.createNativeQuery((id == null ? """
                insert into entidade_mestre (nome,documento,papeis,email,telefone,endereco,ativo)
                values (:nome,cast(:documento as varchar),:papeis,cast(:email as varchar),
                    cast(:telefone as varchar),cast(:endereco as varchar),:ativo)
                """ : """
                update entidade_mestre set nome = :nome, documento = cast(:documento as varchar),
                    papeis = :papeis, email = cast(:email as varchar), telefone = cast(:telefone as varchar),
                    endereco = cast(:endereco as varchar), ativo = :ativo where id = :id
                """) + " returning " + CAMPOS);
        if (id != null) query.setParameter("id", id);
        var row = (Object[]) query.setParameter("nome", dados.nome().strip()).setParameter("documento", documento)
                .setParameter("papeis", dados.papeis().stream().mapToInt(p -> p.bit).sum())
                .setParameter("email", limpar(dados.email())).setParameter("telefone", limpar(dados.telefone()))
                .setParameter("endereco", limpar(dados.endereco())).setParameter("ativo", dados.ativo())
                .getSingleResultOrNull();
        return entidade(exigir(row));
    }

    private Object[] buscar(long id, boolean bloquear) {
        return exigir((Object[]) em.createNativeQuery("select " + CAMPOS + " from entidade_mestre where id = :id"
                + (bloquear ? " for share" : "")).setParameter("id", id).getSingleResultOrNull());
    }

    private static Object[] exigir(Object[] row) {
        if (row == null) throw new EntityNotFoundException("Entidade não encontrada nesta unidade.");
        return row;
    }

    private static void validarPagina(int pagina) {
        if (pagina < 0 || pagina > Integer.MAX_VALUE / 50) throw new BusinessException("Página inválida.");
    }

    private static Entidade entidade(Object[] row) {
        int papeis = ((Number) row[3]).intValue();
        return new Entidade(numero(row[0]), (String) row[1], (String) row[2],
                Arrays.stream(Papel.values()).filter(p -> (papeis & p.bit) != 0).toList(),
                (String) row[4], (String) row[5], (String) row[6], (boolean) row[7]);
    }

    private static long numero(Object valor) { return ((Number) valor).longValue(); }
    private static String limpar(String valor) { return valor == null || valor.isBlank() ? null : valor.strip(); }
}
