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
import org.junit.jupiter.params.provider.ValueSource;

import io.quarkus.test.TestTransaction;
import io.quarkus.test.junit.QuarkusTest;
import mini.system.wms.api.dto.auth.LoginRequest;
import mini.system.wms.api.dto.cadastroProduto.CadastroProdutoRequest;
import mini.system.wms.api.dto.cadastroProduto.CadastroProdutoRequest.EmbalagemRequest;
import mini.system.wms.api.dto.cadastroProduto.ComposicaoPalete;
import mini.system.wms.api.dto.cadastroProduto.ProdutoResponse;
import mini.system.wms.api.dto.cadastroUnidade.CadastroUnidadeRequest;
import mini.system.wms.api.dto.expedicao.CadastroExpedicaoRequest;
import mini.system.wms.api.dto.expedicao.EdicaoExpedicaoRequest;
import mini.system.wms.api.dto.pedido.CadastroPedidoRequest;
import mini.system.wms.api.dto.recebimento.CadastroRecebimentoRequest;
import mini.system.wms.entity.Armazem;
import mini.system.wms.entity.Produto;
import mini.system.wms.entity.UnidadeMedida;
import mini.system.wms.entity.Usuario;
import mini.system.wms.entity.enums.ModoBaixa;
import mini.system.wms.entity.enums.EtapaSaida;
import mini.system.wms.entity.enums.PerfilUsuario;
import mini.system.wms.entity.enums.StatusExpedicao;
import mini.system.wms.entity.enums.StatusPedido;
import mini.system.wms.entity.enums.StatusRecebimento;
import mini.system.wms.entity.enums.TipoArmazem;
import mini.system.wms.entity.enums.OrigemDocumento;
import mini.system.wms.entity.enums.TipoDocumento;
import mini.system.wms.entity.enums.TipoMovimentacao;
import mini.system.wms.entity.enums.TipoPedido;
import mini.system.wms.exception.AcessoNegadoException;
import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.security.SenhaService;

@QuarkusTest
@EnabledIf("isolamentoDisponivel")
class ReaberturaServiceTest {
    @Inject EntityManager em;
    @Inject RecebimentoService recebimentos;
    @Inject mini.system.wms.repository.RecebimentoRepository recebimentoRepository;
    @Inject ExpedicaoService expedicoes;
    @Inject PedidoService pedidos;
    @Inject EstrategiaService estrategias;
    @Inject AuthService auth;
    @Inject SenhaService senhas;
    @Inject ProdutoService produtos;
    @Inject UnidadeMedidaService unidades;
    @Inject ColetorSaidaService coletorSaida;
    @Inject CheckoutService checkout;
    @Inject MovimentacaoEstoqueService estoque;
    @Inject LoteEstoqueService lotes;
    @Inject OperacaoIdempotente operacaoIdempotente;
    @Inject mini.system.wms.integracao.IntegracaoEventos integracoes;

    @ParameterizedTest
    @EnumSource(ModoBaixa.class)
    @TestTransaction
    void separacaoEExpedicaoTemConferenciasIndependentes(ModoBaixa modo) {
        definirUnidade(novaUnidade());
        var un = unidades.criar(new CadastroUnidadeRequest("UN", "Unidade", true));
        var cx = unidades.criar(new CadastroUnidadeRequest("CX", "Caixa", true));
        String codigoCx = "177908016675997";
        Produto produto = produtos.criar(new CadastroProdutoRequest("SAIDA", "Produto", null, un.id, 0, null,
                "7908016675997", List.of(new EmbalagemRequest(cx.id, codigoCx, 4, null, true))));
        recebimentos.confirmar(recebimentos.criar(nota(produto.id, 10)).id);
        estrategias.getPedido().modoBaixa = modo;
        estrategias.getExpedicao().coletoresAtivos = true;
        Long pedidoId = pedidos.criar(new CadastroPedidoRequest(TipoPedido.FISICO, "Teste", null, null,
                List.of(new CadastroPedidoRequest.ItemRequest(produto.id, 4)))).id;
        Long expedicaoId = expedicoes.criar(new CadastroExpedicaoRequest(pedidoId, "Transportadora de teste", null)).id;
        renovarContexto();
        int fisicoAntes = modo == ModoBaixa.RESERVA ? 10 : 6;
        int reservadoAntes = modo == ModoBaixa.RESERVA ? 4 : 0;
        assertSaldos(produto.id, fisicoAntes, reservadoAntes);
        assertEquals(pedidoId, coletorSaida.listar(EtapaSaida.SEPARACAO).getFirst().id());
        assertEquals(0, coletorSaida.listar(EtapaSaida.EXPEDICAO).size());

        assertEquals(4, coletorSaida.ler(EtapaSaida.SEPARACAO, pedidoId, codigoCx).itens().getFirst().quantidadeConferida());
        renovarContexto();
        assertEquals(0, coletorSaida.desfazer(EtapaSaida.SEPARACAO, pedidoId, produto.id).itens().getFirst().quantidadeConferida());
        coletorSaida.ler(EtapaSaida.SEPARACAO, pedidoId, codigoCx);
        coletorSaida.concluirSeparacao(pedidoId);
        renovarContexto();
        assertEquals(0, coletorSaida.listar(EtapaSaida.SEPARACAO).size());
        assertEquals(expedicaoId, coletorSaida.listar(EtapaSaida.EXPEDICAO).getFirst().id());
        assertEquals(0, coletorSaida.detalhes(EtapaSaida.EXPEDICAO, expedicaoId).itens().getFirst().quantidadeConferida());
        assertSaldos(produto.id, fisicoAntes, reservadoAntes);

        coletorSaida.ler(EtapaSaida.EXPEDICAO, expedicaoId, codigoCx);
        assertSaldos(produto.id, fisicoAntes, reservadoAntes);
        assertEquals(StatusExpedicao.EXPEDIDO, expedicoes.expedir(expedicaoId).status);
        renovarContexto();
        assertSaldos(produto.id, 6, 0);
        expedicoes.reabrir(expedicaoId, "Teste");
        renovarContexto();
        assertSaldos(produto.id, 10, 4);
        assertEquals(0, coletorSaida.detalhes(EtapaSaida.EXPEDICAO, expedicaoId).itens().getFirst().quantidadeConferida());
        assertThrows(ConflictException.class, () -> expedicoes.expedir(expedicaoId));
    }

    @Test
    @TestTransaction
    void checkoutDistribuiSeteProdutosEmTresVolumesEExigeNovaLeituraAoReabrir() {
        definirUnidade(novaUnidade());
        estrategias.getRecebimento().autoConfirmar = false;
        estrategias.getPedido().modoBaixa = ModoBaixa.RESERVA;
        estrategias.getExpedicao().checkoutAtivo = true;
        var medida = unidades.criar(new CadastroUnidadeRequest("UN", "Unidade", true));
        var entradas = new java.util.ArrayList<CadastroRecebimentoRequest.ItemRequest>();
        var itensPedido = new java.util.ArrayList<CadastroPedidoRequest.ItemRequest>();
        var codigos = new java.util.ArrayList<String>();
        for (int i = 1; i <= 7; i++) {
            String ean = "00000000000" + i + ((10 - (3 * i) % 10) % 10);
            var produto = produtos.criar(new CadastroProdutoRequest("VOL-" + i, "Produto " + i, null,
                    medida.id, 0, null, ean, null));
            codigos.add(ean);
            entradas.add(new CadastroRecebimentoRequest.ItemRequest(produto.id, 1, BigDecimal.TEN));
            itensPedido.add(new CadastroPedidoRequest.ItemRequest(produto.id, 1));
        }
        recebimentos.confirmar(recebimentos.criar(new CadastroRecebimentoRequest("Fornecedor", null, entradas, null)).id);
        var pedido = pedidos.criar(new CadastroPedidoRequest(TipoPedido.FISICO, "Cliente", null, null, itensPedido));
        for (String ean : codigos) coletorSaida.ler(EtapaSaida.SEPARACAO, pedido.id, ean);
        coletorSaida.concluirSeparacao(pedido.id);
        for (int i = 0; i < 3; i++) {
            var volume = checkout.criarVolume(pedido.id).volumes().getLast();
            for (int item = i; item < (i == 2 ? 7 : i + 1); item++) {
                checkout.embalar(pedido.id, volume.id(), codigos.get(item), 1);
            }
        }
        var pronto = checkout.concluir(pedido.id);
        assertEquals(List.of(1, 1, 5), pronto.volumes().stream().map(v -> v.itens().size()).toList());
        assertEquals(3, pronto.volumes().stream().map(v -> v.codigo()).distinct().count());
        var expedicao = expedicoes.get(pronto.expedicaoId());
        for (var volume : pronto.volumes()) {
            coletorSaida.ler(EtapaSaida.EXPEDICAO, expedicao.id, volume.codigo(), "operador");
        }
        coletorSaida.ler(EtapaSaida.EXPEDICAO, expedicao.id, pronto.volumes().getFirst().codigo(), "outro operador");
        var conferido = coletorSaida.detalhes(EtapaSaida.EXPEDICAO, expedicao.id).checkout();
        assertEquals(3, conferido.volumes().stream().filter(v -> v.lidoEm() != null).count());
        assertEquals("operador", conferido.volumes().getFirst().lidoPor());
        expedicoes.expedir(expedicao.id);
        assertSaldos(itensPedido.getFirst().produtoId(), 0, 0);
        expedicoes.reabrir(expedicao.id, "Supervisor de teste");
        assertSaldos(itensPedido.getFirst().produtoId(), 1, 1);
        var reaberto = coletorSaida.detalhes(EtapaSaida.EXPEDICAO, expedicao.id).checkout();
        assertEquals(3, reaberto.volumes().size());
        assertEquals(0, reaberto.volumes().stream().filter(v -> v.lidoEm() != null).count());
        assertThrows(ConflictException.class, () -> expedicoes.expedir(expedicao.id));
    }

    @Test
    @TestTransaction
    void mudancaDeEstrategiaPreservaConferenciaEFluxoRegistrados() {
        definirUnidade(novaUnidade());
        var un = unidades.criar(new CadastroUnidadeRequest("UN", "Unidade", true));
        String ean = "0123456789012";
        var produto = produtos.criar(new CadastroProdutoRequest("ESTR", "Produto", null,
                un.id, 0, null, ean, null));
        estrategias.getRecebimento().coletorAtivo = true;
        var comNota = recebimentos.criar(nota(produto.id, 3, "NF-ESTR"));
        var semNota = recebimentos.criar(nota(produto.id, 1));
        estrategias.getRecebimento().coletorAtivo = false;
        for (int i = 0; i < 3; i++) recebimentos.conferir(comNota.id, ean, 1);
        recebimentos.concluirColetor(comNota.id);
        recebimentos.confirmarDivergencia(semNota.id, java.util.Map.of(semNota.itens.getFirst().id, 1),
                "Entrada sem nota conferida", "supervisor");
        assertSaldos(produto.id, 4, 0);

        estrategias.getExpedicao().checkoutAtivo = true;
        var entrega = pedidos.criar(new CadastroPedidoRequest(TipoPedido.FISICO, "Entrega", null, null,
                List.of(new CadastroPedidoRequest.ItemRequest(produto.id, 1)),
                mini.system.wms.entity.enums.CanalPedido.ENTREGA));
        estrategias.getExpedicao().checkoutAtivo = false;
        assertEquals(ModoBaixa.RESERVA, entrega.modoBaixa);
        assertEquals(true, checkout.obrigatorio(entrega));
        var balcao = pedidos.criar(new CadastroPedidoRequest(TipoPedido.FISICO, "Balcão", null, null,
                List.of(new CadastroPedidoRequest.ItemRequest(produto.id, 1)),
                mini.system.wms.entity.enums.CanalPedido.BALCAO));
        assertEquals(ModoBaixa.BAIXA_DIRETA, balcao.modoBaixa);
        assertEquals(false, checkout.obrigatorio(balcao));
    }

    @Test
    @TestTransaction
    void gtinDaCaixaSeparaQuarentaEOitoUnidadesDasCincoSoltas() {
        definirUnidade(novaUnidade());
        estrategias.getRecebimento().autoConfirmar = false;
        estrategias.getPedido().modoBaixa = ModoBaixa.RESERVA;
        estrategias.getExpedicao().checkoutAtivo = true;
        var un = unidades.criar(new CadastroUnidadeRequest("UN", "Unidade", true));
        var cx = unidades.criar(new CadastroUnidadeRequest("CX", "Caixa", true));
        String ean = "0123456789012";
        String gtin = "5901234123457";
        Produto produto = produtos.criar(new CadastroProdutoRequest("CTA", "Produto", null,
                un.id, 0, null, ean, List.of(new EmbalagemRequest(cx.id, gtin, 48, null, false))));
        recebimentos.confirmar(recebimentos.criar(nota(produto.id, 53)).id);
        var pedido = pedidos.criar(new CadastroPedidoRequest(TipoPedido.FISICO, "Checkout", null, null,
                List.of(new CadastroPedidoRequest.ItemRequest(produto.id, 53))));
        coletorSaida.ler(EtapaSaida.SEPARACAO, pedido.id, gtin);
        for (int i = 0; i < 5; i++) coletorSaida.ler(EtapaSaida.SEPARACAO, pedido.id, ean);
        coletorSaida.concluirSeparacao(pedido.id);
        assertEquals("SEPARADO", mini.system.wms.api.dto.pedido.PedidoResponse.from(pedido).statusOperacional());

        var soltas = checkout.lerProduto(pedido.id, null, ean, 5, CheckoutService.ModoLeitura.AUTOMATICO)
                .volumes().getFirst();
        var separados = checkout.lerProduto(pedido.id, soltas.id(), gtin, 1, CheckoutService.ModoLeitura.AUTOMATICO);
        var caixa = separados.volumes().getLast();
        assertEquals(2, separados.volumes().size());
        assertEquals(5, separados.volumes().getFirst().itens().getFirst().quantidade());
        assertEquals(48, caixa.itens().getFirst().quantidade());
        assertEquals(true, caixa.caixaFechada());

        checkout.excluirVolume(pedido.id, caixa.id());
        checkout.embalar(pedido.id, soltas.id(), ean, 48);
        var corrigido = checkout.lerProduto(pedido.id, soltas.id(), gtin, 1, CheckoutService.ModoLeitura.TRANSFERIR);
        assertEquals(soltas.codigo(), corrigido.volumes().getFirst().codigo());
        assertEquals(5, corrigido.volumes().getFirst().itens().getFirst().quantidade());
        assertEquals(48, corrigido.volumes().getLast().itens().getFirst().quantidade());

        Long expedicao = checkout.concluir(pedido.id).expedicaoId();
        assertEquals(StatusExpedicao.PENDENTE, expedicoes.get(expedicao).status);
        assertEquals(expedicao, checkout.concluir(pedido.id).expedicaoId());
        assertEquals("CONFERIDO", mini.system.wms.api.dto.pedido.PedidoResponse.from(pedido).statusOperacional());
        assertSaldos(produto.id, 53, 53);
        checkout.reabrir(pedido.id);
        assertEquals("SEPARADO", mini.system.wms.api.dto.pedido.PedidoResponse.from(pedido).statusOperacional());
        assertEquals(expedicao, checkout.concluir(pedido.id).expedicaoId());
    }

    @Test
    @TestTransaction
    void coletorAgrupaPelaNotaEConferenciaNaoMudaEstoqueAteConfirmar() {
        definirUnidade(novaUnidade());
        Produto produto = novoProduto();
        String ean = "0123456789012";
        produtos.atualizar(produto.id, new CadastroProdutoRequest(
                produto.codigo, produto.nome, null, produto.unidadeMedida.id, 0, null, ean, null));
        estrategias.getRecebimento().autoConfirmar = true;
        estrategias.getRecebimento().coletorAtivo = true;
        var item = new CadastroRecebimentoRequest.ItemRequest(produto.id, 1, BigDecimal.TEN);
        var request = new CadastroRecebimentoRequest("Fornecedor de teste", null, List.of(item, item), "s1/45");
        var nota = recebimentos.criar(request);
        assertEquals(StatusRecebimento.RASCUNHO, nota.status);
        assertEquals("S1/45", nota.notaFiscal);

        recebimentos.conferir(nota.id, ean, 1);
        renovarContexto();
        assertEquals(1, conferidas(nota.id));
        assertSaldos(produto.id, 0, 0);
        recebimentos.conferir(nota.id, ean, -1);
        assertEquals(0, conferidas(nota.id));
        recebimentos.conferir(nota.id, ean, 1);
        recebimentos.conferir(nota.id, ean, 1);
        assertEquals(2, conferidas(nota.id));
        assertEquals(StatusRecebimento.CONFIRMADO, recebimentos.concluirColetor(nota.id).status);
        renovarContexto();
        assertSaldos(produto.id, 2, 0);
        recebimentos.reabrir(nota.id, "Teste");
        renovarContexto();
        assertEquals(0, conferidas(nota.id));
        assertSaldos(produto.id, 0, 0);
        assertThrows(ConflictException.class, () -> recebimentos.concluirColetor(nota.id));
    }

    @Test
    @TestTransaction
    void ean13PreservaZeroInicialEImpedeDuplicataNaUnidade() {
        definirUnidade(novaUnidade());
        Produto amostra = novoProduto();
        Long medida = amostra.unidadeMedida.id;
        String ean = "0123456789012";
        Produto primeiro = produtos.criar(new CadastroProdutoRequest("EAN-A", "Caixa", null, medida, 0, null, ean, null));
        renovarContexto();
        assertEquals(ean, produtos.get(primeiro.id).ean13Base());
        assertThrows(ConflictException.class, () -> produtos.criar(
                new CadastroProdutoRequest("EAN-B", "Caixa 2", null, medida, 0, null, ean, null)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0123456789013", "20908016675997"})
    @TestTransaction
    void gtinRejeitaDigitoVerificadorIncorreto(String gtin) {
        definirUnidade(novaUnidade());
        Long medida = novoProduto().unidadeMedida.id;
        assertThrows(BusinessException.class, () -> produtos.criar(
                new CadastroProdutoRequest("EAN-INVALIDO", "Caixa", null, medida, 0, null, gtin, null)));
    }

    @Test
    @TestTransaction
    void embalagemSomaNasLinhasDaNotaEDesfazFatorOriginal() {
        definirUnidade(novaUnidade());
        estrategias.getRecebimento().coletorAtivo = true;
        var un = unidades.criar(new CadastroUnidadeRequest("UN", "Unidade", true));
        var cx = unidades.criar(new CadastroUnidadeRequest("CX", "Caixa", true));
        var pp = unidades.criar(new CadastroUnidadeRequest("PP", "Palete", true));
        String eanPalete = "4006381333931";
        var composicao = new ComposicaoPalete(cx.id, 5, 4, BigDecimal.valueOf(160));
        var caixa = new EmbalagemRequest(cx.id, "5901234123457", 35, null, false);
        Produto produto = produtos.criar(new CadastroProdutoRequest("CONV", "Produto", null,
                un.id, 0, null, "0123456789012", List.of(
                        caixa, new EmbalagemRequest(pp.id, eanPalete, 700, composicao, false))));
        Long notaId = recebimentos.criar(new CadastroRecebimentoRequest("Teste", null, List.of(
                new CadastroRecebimentoRequest.ItemRequest(produto.id, 300, BigDecimal.ONE),
                new CadastroRecebimentoRequest.ItemRequest(produto.id, 400, BigDecimal.ONE)), "700")).id;
        renovarContexto();

        recebimentos.conferir(notaId, eanPalete, 1);
        renovarContexto();
        assertEquals(700, conferidas(notaId));
        assertSaldos(produto.id, 0, 0);
        produtos.atualizar(produto.id, new CadastroProdutoRequest("CONV", "Produto", null,
                un.id, 0, null, null, List.of(caixa, new EmbalagemRequest(pp.id, eanPalete, 500, composicao, false))));
        renovarContexto();
        var palete = ProdutoResponse.from(produtos.get(produto.id)).embalagens().stream()
                .filter(embalagem -> pp.id.equals(embalagem.unidadeMedidaId())).findFirst().orElseThrow();
        assertEquals(500, palete.fatorConversao());
        assertEquals(composicao.lastro(), palete.palete().lastro());
        assertEquals(composicao.camadas(), palete.palete().camadas());
        assertEquals(0, composicao.alturaCm().compareTo(palete.palete().alturaCm()));
        recebimentos.desfazerLeitura(notaId, produto.id);
        renovarContexto();
        assertEquals(0, conferidas(notaId));

        produtos.atualizar(produto.id, new CadastroProdutoRequest("CONV", "Produto", null,
                un.id, 0, null, null, List.of(caixa, new EmbalagemRequest(pp.id, eanPalete, 700, composicao, false))));
        recebimentos.conferir(notaId, eanPalete, 1);
        recebimentos.concluirColetor(notaId);
        renovarContexto();
        assertSaldos(produto.id, 700, 0);
    }

    @Test
    @TestTransaction
    void mesmaUnidadeCaixaUsaFatoresDiferentesPorProduto() {
        definirUnidade(novaUnidade());
        estrategias.getRecebimento().coletorAtivo = true;
        var un = unidades.criar(new CadastroUnidadeRequest("UN", "Unidade", true));
        var cx = unidades.criar(new CadastroUnidadeRequest("CX", "Caixa", true));
        String eanA = "0123456789012";
        String eanB = "5901234123457";
        Produto produtoA = produtos.criar(new CadastroProdutoRequest("A", "Produto A", null,
                un.id, 0, null, null, List.of(new EmbalagemRequest(cx.id, eanA, 48, null, false))));
        Produto produtoB = produtos.criar(new CadastroProdutoRequest("B", "Produto B", null,
                un.id, 0, null, null, List.of(new EmbalagemRequest(cx.id, eanB, 12, null, false))));
        Long nota = recebimentos.criar(new CadastroRecebimentoRequest("Teste", null, List.of(
                new CadastroRecebimentoRequest.ItemRequest(produtoA.id, 48, BigDecimal.ONE),
                new CadastroRecebimentoRequest.ItemRequest(produtoB.id, 12, BigDecimal.ONE)), "48-12")).id;
        renovarContexto();
        recebimentos.conferir(nota, eanA, 1);
        recebimentos.conferir(nota, eanB, 1);
        recebimentos.concluirColetor(nota);
        renovarContexto();
        assertSaldos(produtoA.id, 48, 0);
        assertSaldos(produtoB.id, 12, 0);
    }

    @Test
    @TestTransaction
    void coletorLeGtin14ECodigoInternoDe15Digitos() {
        definirUnidade(novaUnidade());
        estrategias.getRecebimento().coletorAtivo = true;
        var un = unidades.criar(new CadastroUnidadeRequest("UN", "Unidade", true));
        var cx = unidades.criar(new CadastroUnidadeRequest("CX", "Caixa", true));
        var pp = unidades.criar(new CadastroUnidadeRequest("PP", "Palete", true));
        String codigoCx = "177908016675997";
        String gtinPp = "20908016675998";
        Produto produto = produtos.criar(new CadastroProdutoRequest("CODIGO", "Produto", null, un.id, 0,
                null, "7908016675997", List.of(
                        new EmbalagemRequest(cx.id, codigoCx, 48, null, true),
                        new EmbalagemRequest(pp.id, gtinPp, 960, null, false))));
        Long notaId = recebimentos.criar(nota(produto.id, 1008, "CODIGOS")).id;
        renovarContexto();

        recebimentos.conferir(notaId, codigoCx, 1);
        recebimentos.conferir(notaId, gtinPp, 1);
        assertEquals(1008, conferidas(notaId));
        recebimentos.concluirColetor(notaId);
        renovarContexto();
        assertSaldos(produto.id, 1008, 0);
    }

    private int conferidas(Long id) {
        return recebimentos.get(id).itens.stream().mapToInt(item -> item.quantidadeConferida).sum();
    }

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

    @Test
    @TestTransaction
    void custoMedioDeCompraNaoAlteraPrecoDeVendaEEstornoReverteCusto() {
        definirUnidade(novaUnidade());
        Produto produto = novoProduto();
        produtos.atualizar(produto.id, new CadastroProdutoRequest(
                produto.codigo, produto.nome, null, produto.unidadeMedida.id, 0, new BigDecimal("19.90"), null, null));
        estrategias.getRecebimento().autoConfirmar = false;
        estrategias.getPedido().modoBaixa = ModoBaixa.RESERVA;
        recebimentos.confirmar(recebimentos.criar(nota(produto.id, 10)).id);
        var segunda = recebimentos.criar(new CadastroRecebimentoRequest("Fornecedor", null, List.of(
                new CadastroRecebimentoRequest.ItemRequest(produto.id, 5, new BigDecimal("22.00"))), null));
        recebimentos.confirmar(segunda.id);
        renovarContexto();
        Produto comprado = produtos.get(produto.id);
        assertEquals(0, new BigDecimal("14.00").compareTo(comprado.custoMedioUnitario));
        assertEquals(0, new BigDecimal("19.90").compareTo(comprado.precoVenda));
        var hoje = java.time.LocalDate.now();
        assertEquals(0, new BigDecimal("210.00").compareTo(recebimentoRepository.somarValorConfirmado(hoje, hoje)));
        var pedido = pedidos.criar(new CadastroPedidoRequest(TipoPedido.FISICO, "Teste", null, null,
                List.of(new CadastroPedidoRequest.ItemRequest(produto.id, 1))));
        assertEquals(0, new BigDecimal("19.90").compareTo(pedido.itens.getFirst().valorUnitario));
        recebimentos.reabrir(segunda.id, "Autorização do supervisor");
        renovarContexto();
        assertSaldos(produto.id, 10, 1);
        assertEquals(0, BigDecimal.TEN.compareTo(produtos.get(produto.id).custoMedioUnitario));
        assertEquals(0, new BigDecimal("19.90").compareTo(produtos.get(produto.id).precoVenda));
        assertEquals(0, new BigDecimal("100.00").compareTo(recebimentoRepository.somarValorConfirmado(hoje, hoje)));
    }

    @Test
    @TestTransaction
    void divergenciaDeRecebimentoMovimentaApenasQuantidadeFisica() {
        definirUnidade(novaUnidade());
        Produto produto = novoProduto();
        estrategias.getRecebimento().autoConfirmar = false;
        var nota = recebimentos.criar(nota(produto.id, 48, "NF-DIVERGENTE"));
        recebimentos.cancelar(nota.id);
        recebimentos.retomar(nota.id);
        recebimentos.confirmarDivergencia(nota.id, java.util.Map.of(nota.itens.getFirst().id, 47),
                "Uma unidade avariada", "supervisor");
        renovarContexto();
        assertSaldos(produto.id, 47, 0);
        assertEquals(48, recebimentos.get(nota.id).itens.getFirst().quantidade);
        assertEquals(47, recebimentos.get(nota.id).itens.getFirst().quantidadeRecebida);
        recebimentos.reabrir(nota.id, "Autorização do supervisor");
        renovarContexto();
        assertSaldos(produto.id, 0, 0);
    }

    @Test
    @TestTransaction
    void repeticaoDeOperacaoNaoDuplicaMovimento() {
        definirUnidade(novaUnidade());
        Produto produto = novoProduto();
        var chave = java.util.UUID.randomUUID();
        var execucoes = new java.util.concurrent.atomic.AtomicInteger();
        java.util.function.Supplier<Integer> movimentar = () -> {
            execucoes.incrementAndGet();
            estoque.registrarEntrada(produto.id, 2, OrigemDocumento.AJUSTE, 1L, "1", "Teste");
            return 2;
        };
        var dados = List.of("entrada", produto.id, 2);
        assertEquals(2, operacaoIdempotente.executar(chave, dados, movimentar));
        assertEquals(2, ((com.fasterxml.jackson.databind.JsonNode)
                operacaoIdempotente.executar(chave, dados, movimentar)).intValue());
        assertEquals(1, execucoes.get());
        renovarContexto();
        assertSaldos(produto.id, 2, 0);
    }

    @Test
    @TestTransaction
    void inventarioAjustaComRastreabilidadeEImpedeAprovacaoDuplicada() {
        var unidade = novaUnidade();
        definirUnidade(unidade);
        Produto produto = novoProduto();
        var supervisor = new mini.system.wms.entity.Usuario();
        supervisor.armazem = unidade;
        supervisor.login = "supervisor-teste";
        supervisor.perfil = mini.system.wms.entity.enums.PerfilUsuario.SUPERVISOR;
        var autenticado = new mini.system.wms.security.ArmazemAutenticado() {
            @Override
            public mini.system.wms.entity.Usuario exigirUsuario() {
                return supervisor;
            }
        };
        var inventario = new mini.system.wms.resource.InventarioResource(em, estoque, autenticado, integracoes, lotes);
        var contagem = inventario.contar(new mini.system.wms.resource.InventarioResource.Contagem(produto.id, 7, "Contagem física"));
        assertEquals(0, contagem.saldoAnterior());
        inventario.aprovar(contagem.id());
        inventario.aprovar(contagem.id());
        renovarContexto();
        assertSaldos(produto.id, 7, 0);
        assertEquals("supervisor-teste", inventario.listar(0).getFirst().aprovadoPor());
        long movimentos = em.createQuery("""
                select count(m) from MovimentacaoEstoque m where m.origemTipo = 'AJUSTE' and m.origemId = :id
                """, Long.class).setParameter("id", contagem.id()).getSingleResult();
        assertEquals(1L, movimentos);
    }

    @ParameterizedTest
    @EnumSource(ModoBaixa.class)
    @TestTransaction
    void separacaoParcialRecompoeSomenteAQuantidadeNaoAtendida(ModoBaixa modo) {
        definirUnidade(novaUnidade());
        Produto produto = novoProduto();
        String ean = "0123456789012";
        produtos.atualizar(produto.id, new CadastroProdutoRequest(
                produto.codigo, produto.nome, null, produto.unidadeMedida.id, 0, null, ean, null));
        estrategias.getRecebimento().autoConfirmar = false;
        estrategias.getPedido().modoBaixa = modo;
        estrategias.getExpedicao().coletoresAtivos = true;
        recebimentos.confirmar(recebimentos.criar(nota(produto.id, 10)).id);
        var pedido = pedidos.criar(new CadastroPedidoRequest(TipoPedido.FISICO, "Teste", null, null,
                List.of(new CadastroPedidoRequest.ItemRequest(produto.id, 3))));
        coletorSaida.ler(EtapaSaida.SEPARACAO, pedido.id, ean);
        coletorSaida.apontarDivergencia(pedido.id, "Falta na posição", "operador");
        coletorSaida.decidirDivergencia(pedido.id, ColetorSaidaService.Decisao.PARCIAL, "supervisor");
        renovarContexto();
        var atendido = pedidos.get(pedido.id).itens.getFirst();
        assertEquals(1, atendido.quantidade);
        assertEquals(3, atendido.quantidadeSolicitada);
        var expedicao = expedicoes.criar(new CadastroExpedicaoRequest(pedido.id, null, null));
        expedicoes.cancelar(expedicao.id);
        expedicoes.retomar(expedicao.id);
        coletorSaida.ler(EtapaSaida.EXPEDICAO, expedicao.id, ean);
        expedicoes.expedir(expedicao.id);
        renovarContexto();
        assertSaldos(produto.id, 9, 0);
        expedicoes.reabrir(expedicao.id, "Teste");
        renovarContexto();
        assertSaldos(produto.id, 10, 1);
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
        return nota(produtoId, quantidade, null);
    }

    private CadastroRecebimentoRequest nota(Long produtoId, int quantidade, String notaFiscal) {
        return new CadastroRecebimentoRequest("Fornecedor de teste", null,
                List.of(new CadastroRecebimentoRequest.ItemRequest(produtoId, quantidade, BigDecimal.TEN)), notaFiscal);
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
