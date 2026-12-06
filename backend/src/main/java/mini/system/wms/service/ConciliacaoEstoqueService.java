package mini.system.wms.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import mini.system.wms.exception.AcessoNegadoException;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.security.ArmazemAutenticado;

@ApplicationScoped
public class ConciliacaoEstoqueService {
    public enum Situacao { IGUAL, DIVERGENTE, APENAS_ERP, APENAS_WMS }
    public record Erro(int linha, String mensagem) {}
    public record Linha(String sku, String lote, Integer saldoErp, Integer saldoWms, long diferenca, Situacao situacao) {}
    public record Resultado(long unidadeId, String unidade, List<Linha> linhas, List<Erro> erros) {}
    private record Item(String sku, String lote) implements Comparable<Item> {
        @Override public int compareTo(Item outro) {
            int produto = sku.compareTo(outro.sku);
            if (produto != 0) return produto;
            return java.util.Comparator.<String>nullsFirst(String::compareTo).compare(lote, outro.lote);
        }
    }
    private record SaldoErp(int linha, int saldo) {}
    private record ProdutoWms(boolean controlaLote, int total, Map<String, Integer> lotes) {}

    private final EntityManager em;
    private final ArmazemAutenticado autenticado;

    public ConciliacaoEstoqueService(EntityManager em, ArmazemAutenticado autenticado) {
        this.em = em;
        this.autenticado = autenticado;
    }

    public Resultado comparar(String csv) {
        if (!autenticado.ehSupervisor()) throw new AcessoNegadoException("A conciliação exige um supervisor.");
        if (csv == null || csv.isBlank() || csv.length() > 1024 * 1024) {
            throw new BusinessException("Envie um CSV de até 1 MB.");
        }
        var unidade = autenticado.exigirUsuario().armazem;
        var linhas = csv.lines().iterator();
        String cabecalho = linhas.next().replace("\uFEFF", "").strip().toLowerCase(java.util.Locale.ROOT);
        boolean porLote = cabecalho.equals("sku;lote;saldo");
        if (!porLote && !cabecalho.equals("sku;saldo")) {
            throw new BusinessException("Use o cabeçalho sku;saldo ou sku;lote;saldo.");
        }

        var erros = new ArrayList<Erro>();
        var erp = new LinkedHashMap<Item, SaldoErp>();
        var detalharSku = new HashMap<String, Boolean>();
        int numero = 1;
        while (linhas.hasNext()) {
            String linha = linhas.next();
            if (++numero > 10001) throw new BusinessException("Envie até 10.000 linhas por arquivo.");
            if (linha.isBlank()) continue;
            try {
                var campos = CamposCsv.ler(linha, porLote ? 3 : 2, "A linha não corresponde ao cabeçalho do CSV.");
                String sku = campos.getFirst();
                String lote = porLote && !campos.get(1).isBlank() ? campos.get(1) : null;
                if (sku.isBlank() || sku.length() > 255 || (lote != null && lote.length() > 60)) {
                    throw new BusinessException("Confira o SKU e o lote.");
                }
                int saldo = Integer.parseInt(campos.getLast());
                if (saldo < 0) throw new BusinessException("O saldo deve ser inteiro e não negativo.");
                Boolean anterior = detalharSku.putIfAbsent(sku, lote != null);
                if (anterior != null && anterior != (lote != null)) {
                    throw new BusinessException("Compare este SKU pelo total ou pelos lotes em todo o arquivo.");
                }
                if (erp.putIfAbsent(new Item(sku, lote), new SaldoErp(numero, saldo)) != null) {
                    throw new BusinessException("Este SKU e lote já aparecem em outra linha.");
                }
            } catch (BusinessException | NumberFormatException e) {
                erros.add(new Erro(numero, e instanceof NumberFormatException ? "Informe um saldo inteiro válido." : e.getMessage()));
            }
        }
        if (erp.isEmpty() && erros.isEmpty()) throw new BusinessException("Inclua ao menos um saldo do ERP.");
        if (!erros.isEmpty()) return new Resultado(unidade.id, unidade.nome, List.of(), erros);

        var produtos = saldosWms();
        for (var entrada : erp.entrySet()) {
            var item = entrada.getKey();
            var produto = produtos.get(item.sku());
            if (item.lote() != null && produto != null && !produto.controlaLote()) {
                erros.add(new Erro(entrada.getValue().linha(), "O SKU existe no WMS sem controle por lote. Compare o total."));
            }
        }
        if (!erros.isEmpty()) return new Resultado(unidade.id, unidade.nome, List.of(), erros);

        var wms = new HashMap<Item, Integer>();
        for (var entrada : produtos.entrySet()) {
            String sku = entrada.getKey();
            var produto = entrada.getValue();
            if (produto.controlaLote() && detalharSku.getOrDefault(sku, porLote)) {
                produto.lotes().forEach((lote, saldo) -> incluirSaldo(wms, erp, new Item(sku, lote), saldo));
            } else {
                incluirSaldo(wms, erp, new Item(sku, null), produto.total());
            }
        }
        var itens = new TreeSet<>(erp.keySet());
        itens.addAll(wms.keySet());
        return new Resultado(unidade.id, unidade.nome, itens.stream().map(item -> {
            var saldoErp = erp.get(item);
            return linha(item, saldoErp == null ? null : saldoErp.saldo(), wms.get(item));
        }).toList(), List.of());
    }

    private Map<String, ProdutoWms> saldosWms() {
        var dados = em.unwrap(org.hibernate.Session.class).createNativeQuery("""
                select p.codigo,p.controla_lote,p.saldofisico,l.codigo,coalesce(sum(s.quantidade),0)
                from produto p left join lote_estoque l on l.produto_id = p.id
                left join saldo_lote s on s.lote_id = l.id
                group by p.id,l.id
                """, Object[].class).getResultList();
        var produtos = new HashMap<String, ProdutoWms>();
        for (var row : dados) {
            var produto = produtos.computeIfAbsent((String) row[0],
                    sku -> new ProdutoWms((boolean) row[1], ((Number) row[2]).intValue(), new HashMap<>()));
            if (row[3] != null) produto.lotes().put((String) row[3], ((Number) row[4]).intValue());
        }
        return produtos;
    }

    private static void incluirSaldo(Map<Item, Integer> wms, Map<Item, SaldoErp> erp, Item item, int saldo) {
        if (saldo != 0 || erp.containsKey(item)) wms.put(item, saldo);
    }

    private static Linha linha(Item item, Integer erp, Integer wms) {
        Situacao situacao;
        if (erp == null) situacao = Situacao.APENAS_WMS;
        else if (wms == null) situacao = Situacao.APENAS_ERP;
        else situacao = erp.equals(wms) ? Situacao.IGUAL : Situacao.DIVERGENTE;
        long diferenca = (wms == null ? 0L : wms) - (erp == null ? 0L : erp);
        return new Linha(item.sku(), item.lote(), erp, wms, diferenca, situacao);
    }
}
