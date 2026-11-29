package mini.system.wms.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import mini.system.wms.entity.EstrategiaPedido;
import mini.system.wms.entity.enums.TipoPedido;
import mini.system.wms.repository.PedidoRepository;

/**
 * Testes unitários puros (sem container) da matemática de numeração do
 * {@link PedidoNumeroGenerator} (AC-8): prefixo/inicial/incremento, sequências
 * LJ e PV independentes, unicidade revalidada com avanço em colisão.
 */
class PedidoNumeroGeneratorTest {

    private FakePedidoRepository repo;
    private PedidoNumeroGenerator generator;
    private EstrategiaPedido estrategia;

    @BeforeEach
    void setUp() {
        repo = new FakePedidoRepository();
        generator = new PedidoNumeroGenerator(repo);
        estrategia = new EstrategiaPedido();
        estrategia.prefixoFisico = "LJ";
        estrategia.prefixoVirtual = "PV";
        estrategia.numeroInicialFisico = 1000;
        estrategia.numeroInicialVirtual = 1000;
        estrategia.incremento = 1;
    }

    @Test
    void primeiroFisicoUsaOInicial() {
        assertEquals("LJ1000", generator.gerar(estrategia, TipoPedido.FISICO));
    }

    @Test
    void doisFisicosConsecutivosIncrementam() {
        String primeiro = generator.gerar(estrategia, TipoPedido.FISICO);
        repo.registrar(primeiro);
        String segundo = generator.gerar(estrategia, TipoPedido.FISICO);

        assertEquals("LJ1000", primeiro);
        assertEquals("LJ1001", segundo);
    }

    @Test
    void sequenciasFisicaEVirtualSaoIndependentes() {
        String lj = generator.gerar(estrategia, TipoPedido.FISICO);
        repo.registrar(lj);
        String pv = generator.gerar(estrategia, TipoPedido.VIRTUAL);

        assertEquals("LJ1000", lj);
        assertEquals("PV1000", pv);
    }

    @Test
    void respeitaIncrementoCustomizado() {
        estrategia.incremento = 5;
        String primeiro = generator.gerar(estrategia, TipoPedido.FISICO);
        repo.registrar(primeiro);
        String segundo = generator.gerar(estrategia, TipoPedido.FISICO);

        assertEquals("LJ1000", primeiro);
        assertEquals("LJ1005", segundo);
    }

    @Test
    void avancaEmColisaoDeNumero() {
        // Já existe o candidato natural LJ1000; o gerador deve avançar.
        repo.registrar("LJ1000");
        // maxNumeroForPrefix verá 1000, então o próximo já seria 1001 (sem colisão).
        // Força a colisão também em 1001 para exercitar o while.
        repo.registrar("LJ1001");

        String numero = generator.gerar(estrategia, TipoPedido.FISICO);
        assertEquals("LJ1002", numero);
    }

    @Test
    void numeracaoAutomaticaDesativadaEhIgnorada() {
        // NIT-3: o flag é ignorado; a numeração continua automática.
        estrategia.numeracaoAutomaticaAtiva = false;
        assertEquals("LJ1000", generator.gerar(estrategia, TipoPedido.FISICO));
    }

    static class FakePedidoRepository extends PedidoRepository {
        private final Set<String> numeros = new HashSet<>();

        void registrar(String numero) {
            numeros.add(numero);
        }

        @Override
        public boolean existsByNumero(String numero) {
            return numeros.contains(numero);
        }

        @Override
        public int maxNumeroForPrefix(String prefixo) {
            int max = 0;
            for (String n : numeros) {
                if (n.startsWith(prefixo)) {
                    max = Math.max(max, Integer.parseInt(n.substring(prefixo.length())));
                }
            }
            return max;
        }
    }
}
