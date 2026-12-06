package mini.system.wms.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;

import mini.system.wms.api.dto.cadastroProduto.CadastroProdutoRequest;
import mini.system.wms.entity.Produto;
import mini.system.wms.entity.enums.PerfilUsuario;
import mini.system.wms.exception.AcessoNegadoException;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.repository.MovimentacaoEstoqueRepository;
import mini.system.wms.repository.ProdutoRepository;
import mini.system.wms.repository.UnidadeMedidaRepository;
import mini.system.wms.security.ArmazemAutenticado;

@ApplicationScoped
public class CargaInicialEstoqueService {
    private static final String CABECALHO = "sku;nome;unidade;controla_lote;gtin;quantidade;endereco;lote;validade;custo_unitario";

    public record Erro(int linha, String mensagem) {}
    public record Resultado(boolean aplicado, int produtosNovos, int linhasDeSaldo, long unidades, List<Erro> erros) {}
    private record Linha(int numero, CadastroProdutoRequest cadastro, int quantidade, Long endereco, String lote,
            LocalDate validade, BigDecimal custo) {}
    private record Posicao(Long endereco, String lote) {}

    private final ArmazemAutenticado autenticado;
    private final EntityManager em;
    private final ProdutoRepository produtos;
    private final UnidadeMedidaRepository unidades;
    private final MovimentacaoEstoqueRepository movimentos;
    private final ProdutoService cadastro;
    private final EnderecamentoService enderecos;
    private final MovimentacaoEstoqueService estoque;

    public CargaInicialEstoqueService(ArmazemAutenticado autenticado, EntityManager em, ProdutoRepository produtos,
            UnidadeMedidaRepository unidades, MovimentacaoEstoqueRepository movimentos, ProdutoService cadastro,
            EnderecamentoService enderecos, MovimentacaoEstoqueService estoque) {
        this.autenticado = autenticado;
        this.em = em;
        this.produtos = produtos;
        this.unidades = unidades;
        this.movimentos = movimentos;
        this.cadastro = cadastro;
        this.enderecos = enderecos;
        this.estoque = estoque;
    }

    public void exigirSupervisor() {
        if (autenticado.exigirUsuario().perfil != PerfilUsuario.SUPERVISOR) {
            throw new AcessoNegadoException("A carga inicial exige um supervisor desta unidade.");
        }
    }

    public Resultado processar(String csv, boolean aplicar) {
        exigirSupervisor();
        if (csv == null || csv.length() > 1024 * 1024) throw new BusinessException("Envie um CSV de até 1 MB.");
        var texto = csv.lines().iterator();
        if (!texto.hasNext() || !CABECALHO.equalsIgnoreCase(texto.next().replace("\uFEFF", "").strip())) {
            throw new BusinessException("O cabeçalho do CSV não corresponde ao modelo da carga inicial.");
        }

        if (aplicar) {
            em.createNativeQuery("select 1 from pg_advisory_xact_lock(hashtextextended(:chave, 0))")
                    .setParameter("chave", "carga-inicial:" + autenticado.exigirUsuario().armazem.id).getSingleResult();
        }
        var enderecosPorCodigo = new HashMap<String, Long>();
        for (var endereco : enderecos.enderecos()) enderecosPorCodigo.put(endereco.codigo(), endereco.id());
        var grupos = new TreeMap<String, List<Linha>>();
        var erros = new ArrayList<Erro>();
        int numero = 1;
        while (texto.hasNext()) {
            String linha = texto.next();
            if (++numero > 2001) throw new BusinessException("O CSV deve ter no máximo 2.000 linhas de dados.");
            if (linha.isBlank()) continue;
            try {
                var lida = ler(numero, linha, enderecosPorCodigo);
                grupos.computeIfAbsent(lida.cadastro().codigo(), chave -> new ArrayList<>()).add(lida);
            } catch (BusinessException | IllegalArgumentException | java.time.DateTimeException e) {
                erros.add(new Erro(numero, e instanceof BusinessException ? e.getMessage() : "Número ou data inválidos."));
            }
        }
        if (grupos.isEmpty() && erros.isEmpty()) throw new BusinessException("Inclua ao menos uma linha no CSV.");

        var existentes = new HashMap<String, Produto>();
        var gtins = new HashMap<String, String>();
        int novos = 0;
        int saldos = 0;
        long total = 0;
        for (var grupo : grupos.values()) {
            var primeira = grupo.getFirst();
            String sku = primeira.cadastro().codigo();
            var existente = produtos.findByCodigo(sku).orElse(null);
            if (existente == null) novos++;
            else {
                if (aplicar) existente = estoque.lockProdutos(List.of(existente.id)).getFirst();
                existentes.put(sku, existente);
            }
            validarGrupo(grupo, existente, gtins, erros);
            for (var linha : grupo) {
                if (linha.quantidade() > 0) saldos++;
                total += linha.quantidade();
            }
        }
        erros.sort(Comparator.comparingInt(Erro::linha));
        if (!aplicar || !erros.isEmpty()) return new Resultado(false, novos, saldos, total, erros);

        var transacao = UUID.randomUUID();
        for (var grupo : grupos.values()) {
            var dados = grupo.getFirst().cadastro();
            var produto = existentes.get(dados.codigo());
            if (produto == null) produto = cadastro.criar(dados);
            for (var linha : grupo) {
                if (linha.quantidade() > 0) estoque.registrarSaldoInicial(produto.id, linha.quantidade(), linha.custo(),
                        linha.endereco(), linha.lote(), linha.validade(), transacao);
            }
        }
        return new Resultado(true, novos, saldos, total, List.of());
    }

    private void validarGrupo(List<Linha> grupo, Produto existente, Map<String, String> gtins, List<Erro> erros) {
        var primeira = grupo.getFirst();
        var dados = primeira.cadastro();
        long quantidade = grupo.stream().mapToLong(Linha::quantidade).sum();
        if (quantidade > Integer.MAX_VALUE) erros.add(new Erro(primeira.numero(), "Saldo total do SKU acima do limite."));
        if (existente != null && (!existente.ativo || !existente.unidadeMedida.id.equals(dados.unidadeMedidaId())
                || existente.controlaLote != dados.controlaLote()
                || (dados.ean13() != null && !dados.ean13().equals(existente.ean13Base())))) {
            erros.add(new Erro(primeira.numero(), "O SKU existente está inativo ou o cadastro diverge da planilha."));
        }
        if (existente != null && quantidade > 0 && (existente.saldoFisico != 0 || existente.saldoReservado != 0
                || movimentos.count("produto.id", existente.id) > 0)) {
            erros.add(new Erro(primeira.numero(), "O SKU já tem saldo ou movimentações. Use o fluxo de inventário para ajustes."));
        }
        if (dados.ean13() != null) {
            try {
                cadastro.validarCodigoBarras(dados.ean13(), false, existente == null ? null : existente.id);
                String outroSku = gtins.putIfAbsent(dados.ean13(), dados.codigo());
                if (outroSku != null && !outroSku.equals(dados.codigo())) throw new ConflictException("GTIN repetido em SKUs diferentes.");
            } catch (BusinessException | ConflictException e) {
                erros.add(new Erro(primeira.numero(), e.getMessage()));
            }
        }
        var posicoes = new HashSet<Posicao>();
        var validades = new HashMap<String, LocalDate>();
        for (var linha : grupo) {
            if (!dados.equals(linha.cadastro())) erros.add(new Erro(linha.numero(), "Os dados de cadastro do mesmo SKU devem ser iguais."));
            if (!posicoes.add(new Posicao(linha.endereco(), linha.lote()))) {
                erros.add(new Erro(linha.numero(), "SKU, posição e lote repetidos. Some as quantidades em uma única linha."));
            }
            if (linha.lote() != null) {
                LocalDate anterior = validades.putIfAbsent(linha.lote(), linha.validade());
                if (anterior != null && !anterior.equals(linha.validade())) erros.add(new Erro(linha.numero(), "O mesmo lote tem validades diferentes."));
            }
        }
    }

    private Linha ler(int numero, String texto, Map<String, Long> enderecosPorCodigo) {
        var colunas = CamposCsv.ler(texto, 10, "Use dez colunas separadas por ponto e vírgula conforme o modelo.");
        String sku = colunas.get(0);
        String nome = colunas.get(1);
        if (sku.isBlank() || sku.length() > 255 || nome.isBlank() || nome.length() > 255) {
            throw new BusinessException("Informe SKU e nome com até 255 caracteres.");
        }
        var unidade = unidades.findBySigla(colunas.get(2).toUpperCase(Locale.ROOT)).filter(u -> u.ativo)
                .orElseThrow(() -> new BusinessException("Cadastre primeiro a unidade de medida indicada."));
        boolean controla = switch (colunas.get(3).toLowerCase(Locale.ROOT)) {
            case "sim", "true" -> true;
            case "não", "nao", "false", "" -> false;
            default -> throw new BusinessException("Use sim ou não em controla_lote.");
        };
        String gtin = vazioParaNulo(colunas.get(4));
        int quantidade = colunas.get(5).isBlank() ? 0 : Integer.parseInt(colunas.get(5));
        var codigoEndereco = vazioParaNulo(colunas.get(6));
        Long endereco = codigoEndereco == null ? null : enderecosPorCodigo.get(codigoEndereco.toUpperCase(Locale.ROOT));
        if (codigoEndereco != null && endereco == null) throw new BusinessException("Cadastre primeiro o endereço indicado.");
        String lote = vazioParaNulo(colunas.get(7));
        LocalDate validade = colunas.get(8).isBlank() ? null : LocalDate.parse(colunas.get(8));
        BigDecimal custo = colunas.get(9).isBlank() ? null : new BigDecimal(colunas.get(9).replace(',', '.'));
        if (quantidade < 0 || (quantidade == 0 && (endereco != null || lote != null || validade != null || custo != null))) {
            throw new BusinessException("Informe uma quantidade positiva para carregar uma posição, lote ou custo.");
        }
        if (custo != null && (custo.signum() < 0 || custo.scale() > 6 || (long) custo.precision() - custo.scale() > 12)) {
            throw new BusinessException("Informe custo não negativo com até 12 dígitos inteiros e 6 casas decimais.");
        }
        if (lote != null && lote.length() > 60) throw new BusinessException("O lote aceita até 60 caracteres.");
        if (quantidade > 0) LoteEstoqueService.validarRastreio(controla, lote, validade);
        var dados = new CadastroProdutoRequest(sku, nome, null, unidade.id, null, null, gtin, null, controla);
        return new Linha(numero, dados, quantidade, endereco, lote, validade, custo);
    }

    private static String vazioParaNulo(String valor) { return valor.isBlank() ? null : valor; }
}
