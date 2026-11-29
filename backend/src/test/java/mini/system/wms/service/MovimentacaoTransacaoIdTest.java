package mini.system.wms.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import mini.system.wms.entity.MovimentacaoEstoque;
import mini.system.wms.entity.Produto;
import mini.system.wms.entity.enums.OrigemDocumento;
import mini.system.wms.repository.MovimentacaoEstoqueRepository;
import mini.system.wms.repository.ProdutoRepository;

/**
 * Testes unitários puros (sem container) do agrupamento por transação: a
 * sobrecarga com {@code transacaoId} preserva o id informado em todas as
 * movimentações da operação; as assinaturas antigas geram um id próprio por
 * chamada (não nulo e distinto entre operações).
 */
class MovimentacaoTransacaoIdTest {

    private FakeProdutoRepository produtoRepo;
    private FakeMovimentacaoRepository movRepo;
    private MovimentacaoEstoqueService service;

    @BeforeEach
    void setUp() {
        produtoRepo = new FakeProdutoRepository();
        movRepo = new FakeMovimentacaoRepository();
        AlertaEstoqueService alertaNoop = new AlertaEstoqueService(null, null, null) {
            @Override
            public void avaliar(Produto produto, int dispAntes, int dispDepois) {
                // no-op
            }
        };
        service = new MovimentacaoEstoqueService(produtoRepo, movRepo, alertaNoop);

        Produto p = new Produto();
        p.id = 1L;
        p.codigo = "SKU-1";
        p.saldoFisico = 100;
        p.saldoReservado = 0;
        produtoRepo.store(p);
    }

    @Test
    void mesmoTransacaoIdEhPreservadoEmTodasAsMovimentacoesDaOperacao() {
        UUID transacaoId = UUID.randomUUID();

        service.registrarEntrada(1L, 3, OrigemDocumento.RECEBIMENTO, 7L, null, null, transacaoId);
        service.registrarEntrada(1L, 5, OrigemDocumento.RECEBIMENTO, 7L, null, null, transacaoId);

        assertEquals(2, movRepo.persisted.size());
        assertEquals(transacaoId, movRepo.persisted.get(0).transacaoId);
        assertEquals(transacaoId, movRepo.persisted.get(1).transacaoId);
    }

    @Test
    void assinaturaAntigaGeraTransacaoIdProprioPorChamada() {
        service.registrarEntrada(1L, 1, OrigemDocumento.RECEBIMENTO, 7L, null, null);
        service.registrarEntrada(1L, 1, OrigemDocumento.RECEBIMENTO, 7L, null, null);

        assertEquals(2, movRepo.persisted.size());
        UUID primeiro = movRepo.persisted.get(0).transacaoId;
        UUID segundo = movRepo.persisted.get(1).transacaoId;
        assertNotNull(primeiro);
        assertNotNull(segundo);
        assertNotEquals(primeiro, segundo, "cada operação distinta gera seu próprio transacaoId");
    }

    // --- Fakes (sem Mockito) ---

    static class FakeProdutoRepository extends ProdutoRepository {
        private final java.util.Map<Long, Produto> data = new java.util.HashMap<>();

        void store(Produto p) {
            data.put(p.id, p);
        }

        @Override
        public Produto findByIdForUpdate(Long id) {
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
