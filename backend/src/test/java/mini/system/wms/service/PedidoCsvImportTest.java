package mini.system.wms.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import mini.system.wms.api.dto.pedido.CadastroPedidoRequest;
import mini.system.wms.api.dto.pedido.ImportarCsvResult;
import mini.system.wms.api.dto.pedido.ImportarCsvResult.ErroLinha;
import mini.system.wms.entity.Pedido;
import mini.system.wms.entity.Produto;
import mini.system.wms.entity.enums.TipoPedido;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.CsvImportException;
import mini.system.wms.repository.ProdutoRepository;

/**
 * Testes unitários puros (sem container) do parsing e da atomicidade do import
 * CSV de pedidos (§2.7/NIT-1): skip de cabeçalho, coleta de erros por linha,
 * rejeição atômica, tipo obrigatório, plataforma ignorada em FISICO.
 */
class PedidoCsvImportTest {

    private FakeProdutoRepository produtoRepo;
    private CapturingPedidoService service;

    @BeforeEach
    void setUp() {
        produtoRepo = new FakeProdutoRepository();
        // Produtos conhecidos: "A" (id 10) e "B" (id 20).
        produtoRepo.store("A", 10L);
        produtoRepo.store("B", 20L);
        service = new CapturingPedidoService(produtoRepo);
    }

    @Test
    void tipoNuloRejeitadoCom422() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.importarCsv("A,1", null, null, null));
        assertTrue(ex.getMessage().toLowerCase().contains("tipo"));
    }

    @Test
    void importaLinhasValidasConstruindoUmUnicoPedido() {
        ImportarCsvResult result = service.importarCsv("A,2\nB,3", TipoPedido.FISICO, "Cliente X", null);

        assertTrue(result.sucesso());
        assertEquals(2, result.linhasProcessadas());
        // A requisição montada deve conter os dois itens resolvidos por código.
        assertEquals(2, service.capturado.itens().size());
        assertEquals(10L, service.capturado.itens().get(0).produtoId());
        assertEquals(2, service.capturado.itens().get(0).quantidade());
        assertEquals(20L, service.capturado.itens().get(1).produtoId());
        assertEquals(3, service.capturado.itens().get(1).quantidade());
    }

    @Test
    void toleraEIgnoraLinhaDeCabecalho() {
        ImportarCsvResult result = service.importarCsv(
                "codigoProduto,quantidade\nA,1", TipoPedido.FISICO, null, null);

        assertTrue(result.sucesso());
        assertEquals(1, result.linhasProcessadas());
        assertEquals(1, service.capturado.itens().size());
    }

    @Test
    void plataformaIgnoradaParaFisico() {
        service.importarCsv("A,1", TipoPedido.FISICO, null, "Shopee");
        assertNull(service.capturado.plataforma(), "plataforma deve ser ignorada em pedido FISICO");
    }

    @Test
    void plataformaMantidaParaVirtual() {
        service.importarCsv("A,1", TipoPedido.VIRTUAL, null, "Shopee");
        assertEquals("Shopee", service.capturado.plataforma());
    }

    @Test
    void coletaTodosOsErrosERejeitaAtomicamente() {
        CsvImportException ex = assertThrows(CsvImportException.class, () -> service.importarCsv(
                "A,2\nX,1\nB,abc\nA,0\nA,1,2", TipoPedido.FISICO, null, null));

        // Linha 1 (A,2) ok; 2 código desconhecido; 3 qty não numérica;
        // 4 qty não positiva; 5 nº de colunas errado.
        assertEquals(4, ex.getErros().size());
        assertEquals(2, ex.getErros().get(0).linha());
        assertEquals(3, ex.getErros().get(1).linha());
        assertEquals(4, ex.getErros().get(2).linha());
        assertEquals(5, ex.getErros().get(3).linha());
        // Nada foi criado (atomicidade).
        assertNull(service.capturado);
    }

    @Test
    void corpoVazioEhRejeitado() {
        CsvImportException ex = assertThrows(CsvImportException.class,
                () -> service.importarCsv("", TipoPedido.FISICO, null, null));
        assertEquals(1, ex.getErros().size());
        ErroLinha erro = ex.getErros().get(0);
        assertTrue(erro.mensagem().toLowerCase().contains("vazio"));
    }

    // Subclasse que captura a requisição montada e NÃO persiste nada (sem container).
    static class CapturingPedidoService extends PedidoService {
        CadastroPedidoRequest capturado;

        CapturingPedidoService(ProdutoRepository produtoRepo) {
            super(null, produtoRepo, null, null, null);
        }

        @Override
        public Pedido criar(CadastroPedidoRequest request) {
            this.capturado = request;
            Pedido p = new Pedido();
            p.id = 1L;
            p.numero = "LJ1000";
            return p;
        }
    }

    static class FakeProdutoRepository extends ProdutoRepository {
        private final Map<String, Produto> porCodigo = new HashMap<>();

        void store(String codigo, Long id) {
            Produto p = new Produto();
            p.id = id;
            p.codigo = codigo;
            porCodigo.put(codigo, p);
        }

        @Override
        public Optional<Produto> findByCodigo(String codigo) {
            return Optional.ofNullable(porCodigo.get(codigo));
        }
    }
}
