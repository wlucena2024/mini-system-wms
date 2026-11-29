package mini.system.wms.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.sql.DriverManager;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import io.quarkus.test.TestTransaction;
import io.quarkus.test.junit.QuarkusTest;
import mini.system.wms.api.dto.auth.LoginRequest;
import mini.system.wms.api.dto.expedicao.CadastroExpedicaoRequest;
import mini.system.wms.api.dto.expedicao.EdicaoExpedicaoRequest;
import mini.system.wms.api.dto.pedido.CadastroPedidoRequest;
import mini.system.wms.api.dto.recebimento.CadastroRecebimentoRequest;
import mini.system.wms.entity.Armazem;
import mini.system.wms.entity.Produto;
import mini.system.wms.entity.UnidadeMedida;
import mini.system.wms.entity.Usuario;
import mini.system.wms.entity.enums.ModoBaixa;
import mini.system.wms.entity.enums.PerfilUsuario;
import mini.system.wms.entity.enums.StatusExpedicao;
import mini.system.wms.entity.enums.StatusPedido;
import mini.system.wms.entity.enums.StatusRecebimento;
import mini.system.wms.entity.enums.TipoArmazem;
import mini.system.wms.entity.enums.TipoDocumento;
import mini.system.wms.entity.enums.TipoMovimentacao;
import mini.system.wms.entity.enums.TipoPedido;
import mini.system.wms.exception.AcessoNegadoException;
import mini.system.wms.security.SenhaService;

@QuarkusTest
@EnabledIf("isolamentoDisponivel")
class ReaberturaServiceTest {
    @Inject EntityManager em;
    @Inject RecebimentoService recebimentos;
    @Inject ExpedicaoService expedicoes;
    @Inject PedidoService pedidos;
    @Inject EstrategiaService estrategias;
    @Inject AuthService auth;
    @Inject SenhaService senhas;

    static boolean isolamentoDisponivel() {
        String url = System.getenv("WMS_DB_URL");
        String user = System.getenv("WMS_DB_USER");
        String password = System.getenv("WMS_DB_PASSWORD");
        if (url == null || user == null || password == null) return false;
        try (var connection = DriverManager.getConnection(url, user, password);
                var statement = connection.createStatement();
                var result = statement.executeQuery("select to_regprocedure('public.wms_definir_unidade(bigint)') is not null")) {
            return result.next() && result.getBoolean(1);
        } catch (java.sql.SQLException e) {
            return false;
        }
    }

    @Test
    @TestTransaction
    void recebimentoPodeSerEditadoEConfirmadoAposOEstorno() {
        definirUnidade(novaUnidade());
        Produto produto = novoProduto();
        estrategias.getRecebimento().autoConfirmar = false;
        Long id = recebimentos.criar(nota(produto.id, 8)).id;
        recebimentos.confirmar(id);
        renovarContexto();
        assertSaldos(produto.id, 8, 0);

        assertEquals(StatusRecebimento.RASCUNHO, recebimentos.reabrir(id, "Autorização de teste").status);
        renovarContexto();
        assertSaldos(produto.id, 0, 0);
        assertEstorno(TipoMovimentacao.ESTORNO_RECEBIMENTO, id, 8);

        recebimentos.editar(id, nota(produto.id, 5));
        renovarContexto();
        assertEquals(1, recebimentos.get(id).itens.size());
        assertEquals(5, recebimentos.get(id).itens.getFirst().quantidade);
        assertSaldos(produto.id, 0, 0);
        recebimentos.confirmar(id);
        renovarContexto();
        assertSaldos(produto.id, 5, 0);
    }

    @ParameterizedTest
    @EnumSource(ModoBaixa.class)
    @TestTransaction
    void expedicaoReabertaDevolveReservaEAReconfirmacaoDaBaixa(ModoBaixa modo) {
        definirUnidade(novaUnidade());
        Produto produto = novoProduto();
        estrategias.getRecebimento().autoConfirmar = false;
        recebimentos.confirmar(recebimentos.criar(nota(produto.id, 10)).id);
        estrategias.getPedido().modoBaixa = modo;
        Long pedidoId = pedidos.criar(new CadastroPedidoRequest(TipoPedido.FISICO, "Teste", null, null,
                List.of(new CadastroPedidoRequest.ItemRequest(produto.id, 4)))).id;
        Long expedicaoId = expedicoes.criar(new CadastroExpedicaoRequest(pedidoId, null, null)).id;
        renovarContexto();

        expedicoes.expedir(expedicaoId);
        renovarContexto();
        assertSaldos(produto.id, 6, 0);
        assertEquals(StatusExpedicao.PENDENTE, expedicoes.reabrir(expedicaoId, "Autorização de teste").status);
        renovarContexto();
        assertSaldos(produto.id, 10, 4);
        assertEquals(StatusPedido.RESERVADO, pedidos.get(pedidoId).status);
        assertEstorno(TipoMovimentacao.ESTORNO_EXPEDICAO, expedicaoId, 4);

        expedicoes.editar(expedicaoId, new EdicaoExpedicaoRequest("Transportadora de teste", "Ajuste"));
        expedicoes.expedir(expedicaoId);
        renovarContexto();
        assertSaldos(produto.id, 6, 0);
        assertEquals(StatusPedido.EXPEDIDO, pedidos.get(pedidoId).status);
        assertEquals("Transportadora de teste", expedicoes.get(expedicaoId).transportadora);
    }

    @Test
    @TestTransaction
    void exigeSupervisorAtivoDaMesmaUnidadeInclusiveQuandoEleSolicitaAReabertura() {
        Armazem unidade = novaUnidade();
        String senha = UUID.randomUUID().toString();
        String hash = senhas.gerarHash(senha);
        Usuario operador = novoUsuario(unidade, PerfilUsuario.OPERADOR, hash);
        Usuario supervisor = novoUsuario(unidade, PerfilUsuario.SUPERVISOR, hash);
        Usuario outroSupervisor = novoUsuario(novaUnidade(), PerfilUsuario.SUPERVISOR, hash);

        assertThrows(AcessoNegadoException.class,
                () -> auth.autorizarReabertura(new LoginRequest(operador.login, senha), operador));
        assertThrows(AcessoNegadoException.class,
                () -> auth.autorizarReabertura(new LoginRequest(outroSupervisor.login, senha), operador));
        assertThrows(AcessoNegadoException.class,
                () -> auth.autorizarReabertura(new LoginRequest(supervisor.login, "incorreta"), supervisor));
        assertEquals("Operador: " + operador.login + " | Supervisor: " + supervisor.login,
                auth.autorizarReabertura(new LoginRequest(supervisor.login, senha), operador));
        supervisor.trocaSenhaObrigatoria = true;
        assertThrows(AcessoNegadoException.class,
                () -> auth.autorizarReabertura(new LoginRequest(supervisor.login, senha), operador));
    }

    private Armazem novaUnidade() {
        Armazem unidade = new Armazem();
        unidade.tipo = TipoArmazem.ARMAZEM;
        unidade.tipoDocumento = TipoDocumento.CPF;
        unidade.documento = Long.toString(ThreadLocalRandom.current().nextLong(10_000_000_000L, 100_000_000_000L));
        unidade.nome = "Unidade de teste";
        unidade.cep = "00000000";
        unidade.logradouro = "Rua de teste";
        unidade.numero = "1";
        unidade.bairro = "Bairro";
        unidade.cidade = "Cidade";
        unidade.uf = "SP";
        unidade.criadoEm = LocalDateTime.now();
        em.persist(unidade);
        return unidade;
    }

    private void definirUnidade(Armazem unidade) {
        em.createNativeQuery("select public.wms_definir_unidade(?1)").setParameter(1, unidade.id).getSingleResult();
    }

    private Produto novoProduto() {
        UnidadeMedida medida = new UnidadeMedida();
        medida.sigla = "UN";
        medida.descricao = "Unidade";
        em.persist(medida);
        Produto produto = new Produto();
        produto.codigo = "ESTORNO-TESTE";
        produto.nome = "Produto de teste";
        produto.unidadeMedida = medida;
        em.persist(produto);
        return produto;
    }

    private Usuario novoUsuario(Armazem unidade, PerfilUsuario perfil, String hash) {
        Usuario usuario = new Usuario();
        usuario.armazem = unidade;
        usuario.nome = "Usuário de teste";
        usuario.login = UUID.randomUUID().toString();
        usuario.perfil = perfil;
        usuario.senhaHash = hash;
        usuario.criadoEm = LocalDateTime.now();
        em.persist(usuario);
        return usuario;
    }

    private CadastroRecebimentoRequest nota(Long produtoId, int quantidade) {
        return new CadastroRecebimentoRequest("Fornecedor de teste", null,
                List.of(new CadastroRecebimentoRequest.ItemRequest(produtoId, quantidade, BigDecimal.TEN)));
    }

    private void renovarContexto() {
        em.flush();
        em.clear();
    }

    private void assertSaldos(Long id, int fisico, int reservado) {
        Produto produto = em.find(Produto.class, id);
        assertEquals(fisico, produto.saldoFisico);
        assertEquals(reservado, produto.saldoReservado);
    }

    private void assertEstorno(TipoMovimentacao tipo, Long origemId, int quantidade) {
        List<Integer> quantidades = em.createQuery(
                "select quantidade from MovimentacaoEstoque where tipo = :tipo and origemId = :origemId", Integer.class)
                .setParameter("tipo", tipo).setParameter("origemId", origemId).getResultList();
        assertEquals(List.of(quantidade), quantidades);
    }
}
