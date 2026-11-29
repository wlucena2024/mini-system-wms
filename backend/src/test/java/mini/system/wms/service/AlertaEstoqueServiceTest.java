package mini.system.wms.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import mini.system.wms.entity.AlertaEstoque;
import mini.system.wms.entity.EstrategiaEstoque;
import mini.system.wms.entity.Produto;
import mini.system.wms.repository.AlertaEstoqueRepository;

/**
 * Testes unitários puros (sem container) da lógica de cruzamento de limite do
 * {@link AlertaEstoqueService#avaliar} (AC-9): exatamente um alerta no
 * cruzamento; nenhum quando o saldo já estava no limite ou abaixo; nenhum
 * quando o alerta está desativado na estratégia.
 */
class AlertaEstoqueServiceTest {

    private FakeAlertaRepository alertaRepo;
    private final EstrategiaEstoque estrategia = new EstrategiaEstoque();
    private AlertaEstoqueService service;

    @BeforeEach
    void setUp() {
        alertaRepo = new FakeAlertaRepository();
        estrategia.estoqueMinimoPadrao = 1;
        estrategia.alertaBaixoEstoqueAtivo = true;

        EstrategiaService estrategiaStub = new EstrategiaService(null, null, null, null) {
            @Override
            public EstrategiaEstoque getEstoque() {
                return estrategia;
            }
        };
        service = new AlertaEstoqueService(alertaRepo, null, estrategiaStub);
    }

    private Produto produtoComMinimo(int minimo) {
        Produto p = new Produto();
        p.id = 1L;
        p.codigo = "SKU-1";
        p.estoqueMinimo = minimo;
        return p;
    }

    @Test
    void insereExatamenteUmAlertaNoCruzamento() {
        Produto p = produtoComMinimo(2);

        // disponível passa de 5 (acima) para 1 (abaixo) -> cruza
        service.avaliar(p, 5, 1);

        assertEquals(1, alertaRepo.persisted.size());
        AlertaEstoque a = alertaRepo.persisted.get(0);
        assertEquals(1, a.saldoNoMomento);
        assertEquals(2, a.estoqueMinimo);
        assertEquals(false, a.lido);
    }

    @Test
    void naoInsereQuandoJaEstavaNoLimiteOuAbaixo() {
        Produto p = produtoComMinimo(2);

        // anterior já <= mínimo -> nenhum novo alerta
        service.avaliar(p, 2, 1);
        service.avaliar(p, 1, 0);

        assertEquals(0, alertaRepo.persisted.size());
    }

    @Test
    void duasReservasConsecutivasAbaixoGeramUmUnicoAlerta() {
        Produto p = produtoComMinimo(2);

        service.avaliar(p, 4, 2); // cruza (4 > 2, 2 <= 2) -> 1 alerta
        service.avaliar(p, 2, 1); // já abaixo -> nenhum

        assertEquals(1, alertaRepo.persisted.size());
    }

    @Test
    void naoInsereQuandoPermaneceAcimaDoMinimo() {
        Produto p = produtoComMinimo(2);

        service.avaliar(p, 10, 5); // 5 > 2, não cruza

        assertEquals(0, alertaRepo.persisted.size());
    }

    @Test
    void naoInsereQuandoAlertaDesativado() {
        estrategia.alertaBaixoEstoqueAtivo = false;
        Produto p = produtoComMinimo(2);

        service.avaliar(p, 5, 1); // cruzaria, mas alerta off

        assertEquals(0, alertaRepo.persisted.size());
    }

    static class FakeAlertaRepository extends AlertaEstoqueRepository {
        final List<AlertaEstoque> persisted = new ArrayList<>();

        @Override
        public void persist(AlertaEstoque entity) {
            persisted.add(entity);
        }
    }
}
