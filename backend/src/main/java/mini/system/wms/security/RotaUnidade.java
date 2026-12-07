package mini.system.wms.security;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import jakarta.enterprise.context.RequestScoped;
import mini.system.wms.entity.Armazem;
import mini.system.wms.exception.AcessoNegadoException;

@RequestScoped
public class RotaUnidade {
    static final Set<String> OPERACOES = Set.of("agenda-docas", "alertas", "auth", "cargas", "catalogo", "dashboard", "demonstracao", "enderecos",
            "estoque", "estrategias", "expedicoes", "fila-operacional", "financeiro", "integracao",
            "integracoes", "inventarios", "lotes", "menu", "movimentacoes", "pedidos", "produtos", "recebimentos",
            "portal-cliente", "retornos", "transferencias", "unidades", "usuarios");
    private static final Set<String> RESERVADOS = Set.of("admin", "api", "q", "assets", "login", "coletor",
            "alterar-senha", "configuracoes");
    private static final Pattern SLUG = Pattern.compile("[a-z0-9]+(?:-[a-z0-9]+)*");

    private String slug;
    private String caminhoOriginal;

    void iniciar(String slug, String caminhoOriginal) {
        this.slug = slug;
        this.caminhoOriginal = caminhoOriginal;
    }

    public String slug() { return slug; }

    public String caminho(String padrao) {
        return caminhoOriginal == null ? padrao : caminhoOriginal;
    }

    public void exigirAcesso(Armazem unidade) {
        if (slug != null && (unidade == null || !slug.equals(unidade.slug))) {
            throw new AcessoNegadoException("A credencial não pertence à unidade informada na URL.");
        }
    }

    public static String normalizar(String valor) {
        return Normalizer.normalize(valor.strip(), Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("(^-+|-+$)", "");
    }

    public static boolean slugDisponivelParaCadastro(String slug) {
        return slug.length() <= 63 && SLUG.matcher(slug).matches()
                && !OPERACOES.contains(slug) && !RESERVADOS.contains(slug);
    }
}
