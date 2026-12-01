package mini.system.wms.integracao;

import static mini.system.wms.integracao.IntegracaoTipos.*;
import static org.junit.jupiter.api.Assertions.*;

import java.net.InetAddress;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import mini.system.wms.exception.BusinessException;
import mini.system.wms.entity.Armazem;
import mini.system.wms.entity.enums.TipoArmazem;
import mini.system.wms.entity.enums.TipoDocumento;

@QuarkusTest
@EnabledIfEnvironmentVariable(named = "WMS_TESTE_MVP_DESCARTAVEL", matches = "true")
class IntegracaoFilaTest {
    @Inject EntityManager em;
    @Inject IntegracaoDestinos destinos;
    @Inject IntegracaoEventos eventos;
    @Inject IntegracaoFila fila;
    @Inject IntegracaoLogs logs;

    @Test
    void registraCadaTentativaEReusaOIdentificadorDoEvento() {
        long unidade = QuarkusTransaction.requiringNew().call(() -> {
            var loja = new Armazem();
            loja.tipo = TipoArmazem.LOJA;
            loja.tipoDocumento = TipoDocumento.CPF;
            loja.documento = "%011d".formatted(ThreadLocalRandom.current().nextLong(100_000_000_000L));
            loja.nome = "Fila QA";
            loja.cep = "00000000";
            loja.logradouro = loja.bairro = loja.cidade = "QA";
            loja.numero = "1";
            loja.uf = "SP";
            loja.criadoEm = LocalDateTime.now();
            em.persist(loja);
            escopo(loja.id);
            destinos.salvar(null, new EditarDestino("ERP worker QA " + System.nanoTime(), "https://example.com/webhook",
                    Metodo.PATCH, "application/vnd.erp+json", Autenticacao.NENHUMA, null, null,
                    Set.of(Evento.PEDIDO_CONFIRMADO), true));
            eventos.emitir(Evento.PEDIDO_CONFIRMADO, Map.of("id", 91, "numero", "QA-91"));
            return loja.id;
        });

        var primeira = fila.reservar(unidade);
        assertNotNull(primeira);
        assertEquals(1, primeira.tentativa());
        assertTrue(primeira.payload().contains("QA-91"));
        fila.concluir(unidade, primeira, new IntegracaoHttp.Resultado(503, "{\"erro\":\"instável\"}"), 22);
        assertNull(fila.reservar(unidade));

        QuarkusTransaction.requiringNew().run(() -> {
            escopo(unidade);
            em.createNativeQuery("update public.integracao_entrega set proxima_em = now() where id = ?1")
                    .setParameter(1, primeira.id()).executeUpdate();
        });
        var segunda = fila.reservar(unidade);
        assertNotNull(segunda);
        assertEquals(primeira.eventoId(), segunda.eventoId());
        assertEquals(2, segunda.tentativa());
        fila.concluir(unidade, segunda, new IntegracaoHttp.Resultado(200, "{\"confirmacao\":\"OK\",\"token\":\"teste-oculto\"}"), 17);
        assertNull(fila.reservar(unidade));
        QuarkusTransaction.requiringNew().run(() -> {
            escopo(unidade);
            var registros = logs.listar(Direcao.SAIDA, 0);
            assertEquals(200, registros.get(0).status());
            assertEquals(503, registros.get(1).status());
            assertEquals(primeira.id(), registros.get(0).entregaId());
            var detalhe = logs.detalhe(registros.get(0).id());
            assertTrue(detalhe.payload().contains("QA-91"));
            assertTrue(detalhe.resposta().contains("[oculto]"));
            assertFalse(detalhe.resposta().contains("teste-oculto"));
            eventos.emitir(Evento.PEDIDO_CONFIRMADO, Map.of("id", 92));
            eventos.emitir(Evento.PEDIDO_CONFIRMADO, Map.of("id", 93));
        });

        var emEnvio = fila.reservar(unidade);
        assertNotNull(emEnvio);
        QuarkusTransaction.requiringNew().run(() -> {
            escopo(unidade);
            destinos.excluir(destinos.listar().getFirst().id());
            eventos.emitir(Evento.PEDIDO_CONFIRMADO, Map.of("id", 94));
        });
        fila.concluir(unidade, emEnvio, new IntegracaoHttp.Resultado(503, "Indisponível"), 20);
        assertNull(fila.reservar(unidade));

        QuarkusTransaction.requiringNew().run(() -> {
            escopo(unidade);
            var canceladas = (Number) em.createNativeQuery(
                    "select count(*) from public.integracao_entrega where estado = 'CANCELADA'").getSingleResult();
            assertEquals(2L, canceladas.longValue());
            var registros = logs.listar(Direcao.SAIDA, 0);
            assertEquals(3, registros.size());
            assertEquals(emEnvio.id(), registros.getFirst().entregaId());
            assertEquals(503, registros.getFirst().status());
        });
    }

    @Test
    void validaEnderecoPublicoSemFazerConexoes() throws Exception {
        assertEquals("example.com", IntegracaoEndereco.validar("https://example.com/webhook").getHost());
        assertThrows(BusinessException.class, () -> IntegracaoEndereco.validar("http://example.com"));
        assertThrows(BusinessException.class, () -> IntegracaoEndereco.validar("https://api.intranet.local/webhook"));
        assertFalse(IntegracaoEndereco.publico(InetAddress.getByAddress(new byte[]{127, 0, 0, 1})));
        assertFalse(IntegracaoEndereco.publico(InetAddress.getByAddress(new byte[]{10, 10, 0, 1})));
        assertFalse(IntegracaoEndereco.publico(InetAddress.getByAddress(new byte[]{(byte) 169, (byte) 254, 0, 1})));
        assertTrue(IntegracaoEndereco.publico(InetAddress.getByAddress(new byte[]{8, 8, 8, 8})));
    }

    private void escopo(long unidade) {
        em.createNativeQuery("select public.wms_definir_unidade(?1)").setParameter(1, unidade).getSingleResult();
    }
}
