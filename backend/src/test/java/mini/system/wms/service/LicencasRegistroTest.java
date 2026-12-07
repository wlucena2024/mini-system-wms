package mini.system.wms.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;

import mini.system.wms.entity.Armazem;
import mini.system.wms.entity.CompraLicencas;
import mini.system.wms.entity.Usuario;
import mini.system.wms.entity.enums.PerfilUsuario;
import mini.system.wms.entity.enums.TipoArmazem;
import mini.system.wms.entity.enums.TipoDocumento;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.EntityNotFoundException;

@QuarkusTest
class LicencasRegistroTest {
    @Inject EntityManager db;
    @Inject LicencasRegistro registro;
    @Inject ObjectMapper json;

    @Test
    void aplicaPagamentoApenasUmaVezNaUnidadeCorreta() {
        UUID id = UUID.randomUUID();
        long[] unidades = QuarkusTransaction.requiringNew().call(() -> {
            Armazem destino = criarUnidade();
            Armazem outra = criarUnidade();
            Usuario usuario = new Usuario();
            usuario.armazem = destino;
            usuario.nome = "Supervisor QA";
            usuario.login = destino.slug;
            usuario.senhaHash = "nao-utilizada";
            usuario.perfil = PerfilUsuario.SUPERVISOR;
            usuario.criadoEm = LocalDateTime.now();
            usuario.ativo = true;
            db.persist(usuario);
            CompraLicencas compra = new CompraLicencas();
            compra.id = id;
            compra.armazemId = destino.id;
            compra.unidade = destino.slug;
            compra.solicitante = usuario.login;
            compra.quantidade = 2;
            compra.precoUnitario = new BigDecimal("50.00");
            compra.criadoEm = Instant.now();
            compra.estado = "PENDENTE";
            db.persist(compra);
            return new long[] { destino.id, outra.id };
        });
        try {
            assertThrows(ConflictException.class, () -> QuarkusTransaction.requiringNew().run(() -> registro.exigirVaga(unidades[0])));
            assertThrows(EntityNotFoundException.class, () -> registro.buscarCompra(id, unidades[1]));
            var pagamento = json.createObjectNode().put("id", "pay_" + id).put("billingType", "PIX")
                    .put("externalReference", AsaasLicencas.COMPRA + id).put("value", new BigDecimal("30.00"))
                    .put("status", "RECEIVED");
            assertThrows(ConflictException.class, () -> registro.confirmarCompra(id, pagamento));
            pagamento.put("value", new BigDecimal("100.00")).put("status", "CONFIRMED");
            assertEquals("EM_ANALISE", registro.confirmarCompra(id, pagamento).estado());
            assertEquals(1, registro.resumo(unidades[0]).contratadas());
            pagamento.put("status", "RECEIVED");
            assertEquals("PAGA", registro.confirmarCompra(id, pagamento).estado());
            assertEquals("PAGA", registro.confirmarCompra(id, pagamento).estado());
            assertEquals(3, registro.resumo(unidades[0]).contratadas());
            assertEquals(2, registro.resumo(unidades[0]).disponiveis());
            assertEquals(1, registro.resumo(unidades[1]).contratadas());
            QuarkusTransaction.requiringNew().run(() -> registro.exigirVaga(unidades[0]));
            pagamento.put("status", "REFUNDED");
            assertEquals("ESTORNADA", registro.confirmarCompra(id, pagamento).estado());
            assertEquals("ESTORNADA", registro.confirmarCompra(id, pagamento).estado());
            assertEquals(1, registro.resumo(unidades[0]).contratadas());
        } finally {
            QuarkusTransaction.requiringNew().run(() -> {
                db.createQuery("delete from CompraLicencas where id = :id").setParameter("id", id).executeUpdate();
                db.createQuery("delete from Usuario where armazem.id = :id").setParameter("id", unidades[0]).executeUpdate();
                db.createQuery("delete from Armazem where id in :ids")
                        .setParameter("ids", java.util.List.of(unidades[0], unidades[1])).executeUpdate();
            });
        }
    }

    private Armazem criarUnidade() {
        String token = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        Armazem unidade = new Armazem();
        unidade.slug = "licencas-qa-" + token;
        unidade.documento = "QA" + token;
        unidade.nome = "Licenças QA";
        unidade.tipo = TipoArmazem.ARMAZEM;
        unidade.tipoDocumento = TipoDocumento.CNPJ;
        unidade.cep = "00000000";
        unidade.logradouro = "Rua de Teste";
        unidade.numero = "1";
        unidade.bairro = "Centro";
        unidade.cidade = "São Paulo";
        unidade.uf = "SP";
        unidade.criadoEm = LocalDateTime.now();
        db.persist(unidade);
        return unidade;
    }
}
