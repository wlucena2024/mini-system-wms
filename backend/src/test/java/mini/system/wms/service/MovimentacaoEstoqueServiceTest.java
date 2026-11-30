package mini.system.wms.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import mini.system.wms.entity.MovimentacaoEstoque;
import mini.system.wms.entity.Produto;
import mini.system.wms.entity.enums.OrigemDocumento;
import mini.system.wms.entity.enums.TipoMovimentacao;
import mini.system.wms.exception.SaldoInsuficienteException;
import mini.system.wms.repository.MovimentacaoEstoqueRepository;
import mini.system.wms.repository.ProdutoRepository;

/**
 * Testes unitários puros (sem container) do invariante de saldo
 * (FR-4/A-1/AC-7): RESERVA/SAIDA além do saldo lançam
 * {@link SaldoInsuficienteException} e NADA é mutado/persistido.
 */
class MovimentacaoEstoqueServiceTest {

    private FakeProdutoRepository produtoRepo;
    private FakeMovimentacaoRepository movRepo;
    private MovimentacaoEstoqueService service;

    @BeforeEach
    void setUp() {
        produtoRepo = new FakeProdutoRepository();
        movRepo = new FakeMovimentacaoRepository();
        // AlertaEstoqueService não é exercido nos casos de rejeição (nenhuma
        // avaliação ocorre antes da exceção); um stub que não faz nada basta.
        AlertaEstoqueService alertaNoop = new AlertaEstoqueService(null, null, null) {
            @Override
            public void avaliar(Produto produto, int dispAntes, int dispDepois) {
                // no-op
            }
        };
        service = new MovimentacaoEstoqueService(produtoRepo, movRepo, alertaNoop);
    }

    private Produto novoProduto(int fisico, int reservado) {
        Produto p = new Produto();
        p.id = 1L;
        p.codigo = "SKU-1";
        p.saldoFisico = fisico;
        p.saldoReservado = reservado;
        produtoRepo.store(p);
        return p;
    }

    @Test
    void reservaAlemDoDisponivelLancaEnadaMuda() {
        Produto p = novoProduto(5, 4); // disponível = 1

        assertThrows(SaldoInsuficienteException.class, () -> service.registrarReserva(
                1L, 2, OrigemDocumento.PEDIDO, 99L, "LJ1000", null));

        assertEquals(5, p.saldoFisico, "saldo físico não pode mudar");
        assertEquals(4, p.saldoReservado, "saldo reservado não pode mudar");
        assertTrue(movRepo.persisted.isEmpty(), "nenhuma movimentação deve ser gravada");
    }

    @Test
    void saidaAlemDoFisicoLancaEnadaMuda() {
        Produto p = novoProduto(3, 0);

        assertThrows(SaldoInsuficienteException.class, () -> service.registrarSaida(
                1L, 4, OrigemDocumento.EXPEDICAO, 99L, "LJ1000", null));

        assertEquals(3, p.saldoFisico);
        assertEquals(0, p.saldoReservado);
        assertTrue(movRepo.persisted.isEmpty());
    }

    @Test
    void baixaDiretaNaoConsomeSaldoReservado() {
        Produto p = novoProduto(10, 8);
        assertThrows(SaldoInsuficienteException.class, () -> service.registrarSaida(
                p.id, 3, OrigemDocumento.PEDIDO, 1L, "P1", "Baixa direta"));
        assertEquals(10, p.saldoFisico);
        assertEquals(8, p.saldoReservado);
        assertTrue(movRepo.persisted.isEmpty());
    }

    @Test
    void reservaDentroDoDisponivelAtualizaSaldoEGravaLedger() {
        Produto p = novoProduto(5, 0);

        MovimentacaoEstoque mov = service.registrarReserva(
                1L, 3, OrigemDocumento.PEDIDO, 99L, "LJ1000", null);

        assertEquals(5, p.saldoFisico);
        assertEquals(3, p.saldoReservado);
        assertEquals(1, movRepo.persisted.size());
        assertSame(mov, movRepo.persisted.get(0));
        assertEquals(TipoMovimentacao.RESERVA, mov.tipo);
        assertEquals(3, mov.quantidade);
    }

    @Test
    void entradaSemprePermitidaEGravaLedger() {
        Produto p = novoProduto(2, 0);

        service.registrarEntrada(1L, 10, OrigemDocumento.RECEBIMENTO, 7L, null, null);

        assertEquals(12, p.saldoFisico);
        assertEquals(1, movRepo.persisted.size());
        assertEquals(TipoMovimentacao.ENTRADA, movRepo.persisted.get(0).tipo);
    }

    @Test
    void lockProdutosTravaIdsDistintosEmOrdemCrescente() {
        Produto a = novoProduto(1, 0);
        a.id = 3L;
        produtoRepo.store(a);
        Produto b = new Produto();
        b.id = 1L;
        produtoRepo.store(b);
        Produto c = new Produto();
        c.id = 2L;
        produtoRepo.store(c);

        service.lockProdutos(List.of(3L, 1L, 2L, 1L));

        assertEquals(List.of(1L, 2L, 3L), produtoRepo.lockOrder,
                "locks devem ser adquiridos por id crescente, sem duplicatas");
    }

    // --- Fakes (sem Mockito) ---

    static class FakeProdutoRepository extends ProdutoRepository {
        @Override
        public void recarregarTravado(Produto produto) {
            // Os produtos deste teste já estão em memória.
        }
        private final java.util.Map<Long, Produto> data = new java.util.HashMap<>();
        final List<Long> lockOrder = new ArrayList<>();

        void store(Produto p) {
            data.put(p.id, p);
        }

        @Override
        public Produto findByIdForUpdate(Long id) {
            lockOrder.add(id);
            return data.get(id);
        }
    }

    static class FakeMovimentacaoRepository extends MovimentacaoEstoqueRepository {
        final List<MovimentacaoEstoque> persisted = new ArrayList<>();

        @Override
        public void persist(MovimentacaoEstoque entity) {
            persisted.add(entity);
        }
    }
}
