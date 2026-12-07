package mini.system.wms.resource;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import mini.system.wms.entity.Armazem;
import mini.system.wms.entity.Usuario;
import mini.system.wms.entity.enums.PerfilUsuario;
import mini.system.wms.entity.enums.TipoArmazem;
import mini.system.wms.entity.enums.TipoDocumento;
import mini.system.wms.security.JwtService;
import mini.system.wms.security.SenhaService;
import mini.system.wms.util.HorarioOperacional;

@QuarkusTest
@TestProfile(IsolamentoArmazemResourceTest.Autenticado.class)
@EnabledIfEnvironmentVariable(named = "WMS_TESTE_MVP_DESCARTAVEL", matches = "true")
class IntegracaoResourceTest {
    private static final String API = "/api/integracao/v1";
    private static final String CONFIG = "/api/integracoes";
    private static final List<String> TODOS = List.of(
            "PEDIDOS", "RECEBIMENTOS", "FATURAMENTO", "ESTOQUE_LEITURA", "ESTOQUE_AJUSTE", "EXPEDICAO");

    record Unidade(long id, String token) {}

    @Inject EntityManager em;
    @Inject JwtService jwt;
    @Inject SenhaService senhas;

    @Test
    void acompanhaPrevisaoPorProdutoComAtrasoEExcedente() {
        var loja = unidade(TipoArmazem.LOJA);
        var outra = unidade(TipoArmazem.LOJA);
        String slug = given().auth().oauth2(loja.token()).get("/api/auth/eu").then().statusCode(200).extract().path("armazemSlug");
        String api = "/api/" + slug + "/integracoes/v1";
        String previsoes = api + "/recebimentos/previsoes";
        String token = chave(loja, List.of("RECEBIMENTOS")).getString("token");
        String semEscopo = chave(loja, List.of("ESTOQUE_LEITURA")).getString("token");
        int fornecedor = given().auth().oauth2(loja.token()).contentType(ContentType.JSON)
                .body(Map.of("nome", "Fornecedor da previsão", "papeis", List.of("FORNECEDOR"), "ativo", true))
                .post("/api/catalogo/dados-mestres").then().statusCode(201).extract().path("id");
        String sku = produto(loja);
        String excedente = produto(loja);
        var cadastro = Map.of("fornecedorId", fornecedor, "referencia", "OC-QA",
                "previstaPara", mini.system.wms.util.HorarioOperacional.hoje().minusDays(2).toString(),
                "itens", List.of(Map.of("codigoProduto", sku, "quantidade", 5)));
        String chave = UUID.randomUUID().toString();
        var criada = api(token, cadastro, chave).post(previsoes).then().statusCode(201)
                .body("previsao.situacao", equalTo("ABERTA")).body("previsao.atrasada", equalTo(true));
        int id = criada.extract().path("previsao.id");
        api(token, cadastro, chave).post(previsoes).then().statusCode(201).body("previsao.id", equalTo(id));
        api(token, cadastro).post(previsoes).then().statusCode(409);
        given().auth().oauth2(semEscopo).get(previsoes).then().statusCode(403);
        given().auth().oauth2(outra.token()).get("/api/recebimentos/previsoes/{id}", id).then().statusCode(404);

        int primeira = api(token, Map.of("previsaoId", id, "notaFiscal", "NF-PREV-01", "itens",
                List.of(Map.of("codigoProduto", sku, "quantidade", 2, "custoUnitario", 10))))
                .post(api + "/recebimentos").then().statusCode(201).body("previsaoId", equalTo(id))
                .body("fornecedorId", equalTo(fornecedor)).extract().path("id");
        given().auth().oauth2(token).get(previsoes + "/{id}", id).then().statusCode(200)
                .body("previsao.recebida", equalTo(0)).body("notas[0].status", equalTo("RASCUNHO"));
        api(token, Map.of()).post(api + "/recebimentos/{id}/confirmar", primeira).then().statusCode(200);
        given().auth().oauth2(token).queryParam("busca", "OC-QA").get(previsoes).then().statusCode(200)
                .body("[0].situacao", equalTo("PARCIAL")).body("[0].pendente", equalTo(3));

        int segunda = api(token, Map.of("previsaoId", id, "notaFiscal", "NF-PREV-02", "itens",
                List.of(Map.of("codigoProduto", excedente, "quantidade", 3, "custoUnitario", 10))))
                .post(api + "/recebimentos").then().statusCode(201).extract().path("id");
        api(token, Map.of()).post(api + "/recebimentos/{id}/confirmar", segunda).then().statusCode(200);
        given().auth().oauth2(token).get(previsoes + "/{id}", id).then().statusCode(200)
                .body("previsao.situacao", equalTo("COM_DIVERGENCIA"))
                .body("previsao.pendente", equalTo(3)).body("previsao.excedente", equalTo(3));
        String alertas = "/api/" + slug + "/alertas/central";
        for (String tipo : List.of("RECEBIMENTO_ATRASADO", "DIVERGENCIA_RECEBIMENTO")) {
            given().auth().oauth2(loja.token()).queryParam("tipo", tipo).get(alertas).then().statusCode(200)
                    .body("alertas.destinoId", hasItem(id));
        }

        given().auth().oauth2(loja.token()).contentType(ContentType.JSON)
                .body(Map.of("decisao", "ENCERRADA", "motivo", "Fornecedor confirmou a diferença"))
                .post("/api/recebimentos/previsoes/{id}/decidir", id).then().statusCode(200)
                .body("previsao.situacao", equalTo("ENCERRADA")).body("previsao.atrasada", equalTo(false));
        api(token, Map.of("previsaoId", id, "itens", List.of(Map.of("codigoProduto", sku, "quantidade", 3))))
                .post(api + "/recebimentos").then().statusCode(409);
    }

    @Test
    void editaEscoposDaCredencialSemTrocarToken() {
        var unidade = unidade(TipoArmazem.LOJA);
        var outra = unidade(TipoArmazem.LOJA);
        var criada = chave(unidade, List.of("ESTOQUE_LEITURA"));
        String id = criada.getString("credencial.id");
        String token = criada.getString("token");
        String slug = given().auth().oauth2(unidade.token()).get("/api/auth/eu").then().statusCode(200).extract().path("armazemSlug");
        String rota = "/api/" + slug + "/integracoes/credenciais/" + id;
        String integracao = "/api/" + slug + "/integracoes/v1";
        var alteracao = Map.of("nome", "ERP revisado", "escopos", List.of("DADOS_MESTRES_LEITURA"));
        given().auth().oauth2(token).get(integracao + "/estoque").then().statusCode(200);
        given().auth().oauth2(token).get(integracao + "/dados-mestres").then().statusCode(403);
        given().auth().oauth2(outra.token()).contentType(ContentType.JSON).body(alteracao)
                .put(CONFIG + "/credenciais/" + id).then().statusCode(404);
        given().auth().oauth2(unidade.token()).contentType(ContentType.JSON)
                .body(Map.of("nome", "ERP revisado", "escopos", List.of())).put(rota).then().statusCode(422);
        given().auth().oauth2(unidade.token()).contentType(ContentType.JSON).body(alteracao)
                .put(rota).then().statusCode(200).body("id", equalTo(id)).body("nome", equalTo("ERP revisado"))
                .body("criadoEm", equalTo(criada.getString("credencial.criadoEm")))
                .body("escopos", equalTo(List.of("DADOS_MESTRES_LEITURA"))).body("$", not(hasKey("token")));
        given().auth().oauth2(token).get(integracao + "/estoque").then().statusCode(403);
        given().auth().oauth2(token).get(integracao + "/dados-mestres").then().statusCode(200);
        given().auth().oauth2(unidade.token()).post(rota + "/revogar").then().statusCode(204);
        given().auth().oauth2(unidade.token()).contentType(ContentType.JSON).body(alteracao)
                .put(rota).then().statusCode(409);
        given().auth().oauth2(token).get(integracao + "/dados-mestres").then().statusCode(401);
    }

    @Test
    void dadosMestresIsolamUnidadesEIntegramDocumentos() {
        var loja = unidade(TipoArmazem.LOJA);
        var outra = unidade(TipoArmazem.LOJA);
        String slug = given().auth().oauth2(loja.token()).get("/api/auth/eu").then().statusCode(200).extract().path("armazemSlug");
        String tela = "/api/" + slug + "/catalogo/dados-mestres";
        String api = "/api/" + slug + "/integracoes/v1";
        String cargas = "/api/" + slug + "/cargas";
        String token = chave(loja, List.of("DADOS_MESTRES_LEITURA", "DADOS_MESTRES_ESCRITA",
                "PEDIDOS", "ESTOQUE_AJUSTE", "RECEBIMENTOS", "EXPEDICAO")).getString("token");
        String leitura = chave(loja, List.of("DADOS_MESTRES_LEITURA")).getString("token");
        var cadastro = Map.of("nome", "Parceiro QA", "documento", "529.982.247-25",
                "papeis", List.of("CLIENTE", "FORNECEDOR", "TRANSPORTADORA"), "ativo", true);
        api(leitura, cadastro).post(api + "/dados-mestres").then().statusCode(403);
        String idempotencia = UUID.randomUUID().toString();
        int id = api(token, cadastro, idempotencia).post(api + "/dados-mestres").then().statusCode(201)
                .body("documento", equalTo("52998224725")).extract().path("id");
        api(token, cadastro, idempotencia).post(api + "/dados-mestres").then().statusCode(201).body("id", equalTo(id));
        api(token, cadastro).post(api + "/dados-mestres").then().statusCode(409);
        given().auth().oauth2(outra.token()).get("/api/catalogo/dados-mestres/{id}", id).then().statusCode(404);
        given().auth().oauth2(loja.token()).queryParam("papel", "FORNECEDOR").queryParam("busca", "982")
                .get(tela).then().statusCode(200).body("[0].id", equalTo(id));
        given().auth().oauth2(loja.token()).get("/api/" + slug + "/catalogo/transportadoras")
                .then().statusCode(200).body("[0].id", equalTo(id));

        String sku = produto(loja);
        api(token, Map.of("codigoProduto", sku, "quantidade", 4, "motivo", "Estoque QA"))
                .post(api + "/ajustes-estoque").then().statusCode(201);
        var itens = List.of(Map.of("codigoProduto", sku, "quantidade", 1, "custoUnitario", 10));
        int pedido = api(token, Map.of("tipo", "FISICO", "clienteId", id, "itens", itens))
                .post(api + "/pedidos").then().statusCode(201).body("clienteId", equalTo(id))
                .body("cliente", equalTo("Parceiro QA")).extract().path("id");
        api(token, Map.of("fornecedorId", id, "notaFiscal", "NF-QA", "itens", itens)).post(api + "/recebimentos").then().statusCode(201)
                .body("fornecedorId", equalTo(id)).body("fornecedor", equalTo("Parceiro QA"));
        int expedicao = api(token, Map.of("pedidoId", pedido, "transportadoraId", id))
                .post(api + "/expedicoes").then().statusCode(201).body("transportadoraId", equalTo(id)).extract().path("id");
        api(token, Map.of()).post(api + "/expedicoes/{id}/confirmar", expedicao).then().statusCode(200);
        var alteracao = new java.util.HashMap<String, Object>(cadastro);
        alteracao.put("nome", "Parceiro renomeado");
        api(token, alteracao).put(api + "/dados-mestres/{id}", id).then().statusCode(200);
        api(token, Map.of("fornecedorId", id, "notaFiscal", "NF-QA", "itens", itens))
                .post(api + "/recebimentos").then().statusCode(409);
        int retirada = api(token, Map.of("tipo", "FISICO", "canalOperacional", "BALCAO", "clienteId", id, "itens", itens))
                .post(api + "/pedidos").then().statusCode(201).extract().path("id");
        int expedicaoBalcao = api(token, Map.of("pedidoId", retirada))
                .post(api + "/expedicoes").then().statusCode(201).extract().path("id");
        api(token, Map.of()).post(api + "/expedicoes/{id}/confirmar", expedicaoBalcao).then().statusCode(200);

        given().auth().oauth2(loja.token()).get(cargas + "/expedicoes").then().statusCode(200)
                .body("id", allOf(hasItem(expedicao), not(hasItem(expedicaoBalcao))))
                .body("find { it.id == " + expedicao + " }.expedidoEm", notNullValue());
        given().auth().oauth2(loja.token()).contentType(ContentType.JSON)
                .body(Map.of("transportadoraId", id, "expedicoes", List.of(expedicaoBalcao))).post(cargas)
                .then().statusCode(409).body("message", containsString("retirada no balcão"));
        given().auth().oauth2(loja.token()).get(cargas + "/pendencias").then().statusCode(200)
                .body("totais.CARGA", equalTo(1)).body("registros.id", contains(expedicao));
        String ontem = HorarioOperacional.hoje().minusDays(1).toString();
        String estrategia = "/api/" + slug + "/estrategias/rastreio";
        api(loja.token(), Map.of("automatico", true, "prefixo", "TST-", "proximo", 37, "digitos", 4))
                .put(estrategia).then().statusCode(200).body("proximo", equalTo(37));
        UUID chaveCarga = UUID.randomUUID();
        var preparacao = Map.of("transportadoraId", id, "expedicoes", List.of(expedicao),
                "coletaPrevista", ontem, "entregaPrevista", ontem);
        int carga = given().auth().oauth2(loja.token()).contentType(ContentType.JSON)
                .header("Idempotency-Key", chaveCarga).body(preparacao).post(cargas)
                .then().statusCode(200).extract().as(Integer.class);
        given().auth().oauth2(loja.token()).contentType(ContentType.JSON)
                .header("Idempotency-Key", chaveCarga).body(preparacao).post(cargas)
                .then().statusCode(200).body(equalTo(String.valueOf(carga)));
        given().auth().oauth2(loja.token()).get(cargas + "/{id}", carga).then().statusCode(200)
                .body("carga.rastreio", equalTo("TST-0037")).body("carga.rastreioInterno", equalTo("TST-0037"));
        given().auth().oauth2(loja.token()).get(estrategia).then().statusCode(200).body("proximo", equalTo(38));
        validarAgendaDaCarga(loja, slug, carga);
        given().auth().oauth2(loja.token()).contentType(ContentType.JSON)
                .post(cargas + "/{id}/expedicoes/{expedicao}", carga, expedicaoBalcao)
                .then().statusCode(409).body("message", containsString("retirada no balcão"));
        given().auth().oauth2(loja.token()).get(cargas + "/expedicoes").then().statusCode(200).body("id", empty());
        given().auth().oauth2(loja.token()).queryParam("etapa", "COLETA").queryParam("transportadora", "RENOMEADO")
                .get(cargas + "/pendencias").then().statusCode(200).body("totais.CARGA", equalTo(0))
                .body("totais.COLETA", equalTo(1)).body("registros.id", contains(carga))
                .body("registros.atrasada", contains(true));
        given().auth().oauth2(loja.token()).queryParam("etapa", "COLETA").queryParam("transportadora", "Outra")
                .get(cargas + "/pendencias").then().statusCode(200).body("totais.COLETA", equalTo(0));
        String central = "/api/" + slug + "/alertas/central";
        int alerta = given().auth().oauth2(loja.token()).queryParam("tipo", "COLETA_ATRASADA")
                .get(central).then().statusCode(200).body("alertas.destinoId", hasItem(carga)).extract().path("alertas[0].id");
        String tratativa = central + "/" + alerta + "/tratativa";
        String operador = operador(loja, false);
        int responsavel = given().auth().oauth2(operador).get("/api/auth/eu").then().statusCode(200).extract().path("id");
        var acao = Map.of("revisao", 0, "responsavelId", responsavel, "proximaAcao", "Ligar para a transportadora",
                "prazo", ontem, "situacao", "PENDENTE");
        api(operador, acao).put(tratativa).then().statusCode(403);
        api(loja.token(), acao).put(tratativa).then().statusCode(200).body("historico[0].responsavelId", equalTo(responsavel));
        given().auth().oauth2(loja.token()).queryParam("tipo", "COLETA_ATRASADA").get(central).then().statusCode(200)
                .body("alertas[0].tratativa.atrasada", equalTo(true));
        api(operador, Map.of("revisao", 1, "responsavelId", responsavel, "proximaAcao", "Ligação registrada",
                "prazo", ontem, "situacao", "ACAO_CONCLUIDA")).put(tratativa).then().statusCode(200)
                .body("historico.size()", equalTo(2));
        given().auth().oauth2(loja.token()).contentType(ContentType.JSON).body(Map.of("evento", "COLETA"))
                .post(cargas + "/{id}/eventos", carga).then().statusCode(200);
        given().auth().oauth2(loja.token()).contentType(ContentType.JSON)
                .body(Map.of("evento", "OCORRENCIA", "observacao", "Veículo aguardando liberação"))
                .post(cargas + "/{id}/eventos", carga).then().statusCode(200);
        given().auth().oauth2(loja.token()).queryParam("etapa", "ENTREGA")
                .get(cargas + "/pendencias").then().statusCode(200).body("totais.COLETA", equalTo(0))
                .body("registros.id", contains(carga)).body("registros.minutos", contains(notNullValue()))
                .body("registros.ocorrencia", contains("Veículo aguardando liberação"));
        String hoje = HorarioOperacional.hoje().toString();
        given().auth().oauth2(loja.token()).contentType(ContentType.JSON).body(Map.of("entregaPrevista", hoje))
                .put(cargas + "/{id}/prazos", carga).then().statusCode(200)
                .body("carga.coletaPrevista", equalTo(ontem)).body("carga.entregaPrevista", equalTo(hoje));
        given().auth().oauth2(loja.token()).queryParam("etapa", "ENTREGA")
                .get(cargas + "/pendencias").then().statusCode(200).body("registros.atrasada", contains(false));
        given().auth().oauth2(loja.token()).contentType(ContentType.JSON).body(Map.of("evento", "ENTREGA"))
                .post(cargas + "/{id}/eventos", carga).then().statusCode(200);
        given().auth().oauth2(loja.token()).queryParam("etapa", "ENTREGA").get(cargas + "/pendencias")
                .then().statusCode(200).body("totais.ENTREGA", equalTo(0));
        given().auth().oauth2(loja.token()).get("/api/" + slug + "/dashboard/metas/TRANSPORTE").then().statusCode(200)
                .body("realizado", equalTo(1)).body("dias.realizado", contains(1));
        testarPortalEDevolucao(loja, outra, slug, id, pedido, carga);
        alteracao.put("ativo", false);
        api(token, alteracao).put(api + "/dados-mestres/{id}", id).then().statusCode(200);
        given().auth().oauth2(leitura).get(api + "/dados-mestres/{id}", id).then().statusCode(200).body("ativo", equalTo(false));
        given().auth().oauth2(token).get(api + "/pedidos/{id}", pedido).then().statusCode(200)
                .body("cliente", equalTo("Parceiro QA"));
        api(token, Map.of("tipo", "FISICO", "clienteId", id, "itens", itens)).post(api + "/pedidos").then().statusCode(409);
    }

    private static void validarAgendaDaCarga(Unidade loja, String slug, int carga) {
        String rota = "/api/" + slug + "/agenda-docas";
        int doca = api(loja.token(), Map.of("nome", "Doca 01")).post(rota + "/docas")
                .then().statusCode(200).extract().path("id");
        String data = HorarioOperacional.hoje().toString();
        var dados = Map.of("docaId", doca, "tipo", "CARGA", "referenciaId", carga, "placa", "ABC1D23",
                "inicio", data + "T08:00", "fim", data + "T09:00");
        int id = api(loja.token(), dados).post(rota).then().statusCode(200).extract().as(Integer.class);
        api(loja.token(), dados).post(rota).then().statusCode(409).body("message", containsString("já está reservada"));
        api(loja.token(), Map.of("estado", "SAIU")).put(rota + "/{id}/estado", id).then().statusCode(409);
        for (String estado : List.of("CHEGOU", "EM_OPERACAO", "SAIU")) {
            api(loja.token(), Map.of("estado", estado)).put(rota + "/{id}/estado", id).then().statusCode(204);
        }
        given().auth().oauth2(loja.token()).queryParam("dia", data).get(rota).then().statusCode(200)
                .body("horarios[0].estado", equalTo("SAIU")).body("horarios[0].saida", notNullValue());
    }

    private static void testarPortalEDevolucao(Unidade loja, Unidade outra, String slug, int cliente, int pedido, int carga) {
        String prefixo = "/api/" + slug;
        String gestao = prefixo + "/catalogo/dados-mestres/" + cliente + "/portal";
        String portal = prefixo + "/portal-cliente";
        String link = given().auth().oauth2(loja.token()).post(gestao).then().statusCode(200)
                .header("Cache-Control", "no-store").extract().path("caminho");
        String token = link.substring(link.indexOf('#') + 1);
        given().get(portal).then().statusCode(401);
        given().auth().oauth2(token).get(portal).then().statusCode(200).body("pedidos.id", hasItem(pedido));
        String slugOutra = given().auth().oauth2(outra.token()).get("/api/auth/eu").then().statusCode(200).extract().path("armazemSlug");
        given().auth().oauth2(token).get("/api/" + slugOutra + "/portal-cliente").then().statusCode(401);
        int outroCliente = api(loja.token(), Map.of("nome", "Cliente sem pedidos QA", "papeis", List.of("CLIENTE"), "ativo", true))
                .post(prefixo + "/catalogo/dados-mestres").then().statusCode(201).extract().path("id");
        String outroLink = given().auth().oauth2(loja.token()).post(prefixo + "/catalogo/dados-mestres/" + outroCliente + "/portal")
                .then().statusCode(200).extract().path("caminho");
        String outroToken = outroLink.substring(outroLink.indexOf('#') + 1);
        String pedidoPortal = portal + "/pedidos/" + pedido;
        given().auth().oauth2(outroToken).get(pedidoPortal).then().statusCode(404);
        byte[] anexo = "%PDF-1.4\n%%EOF".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        api(loja.token(), Map.of("recebidoPor", "Recebedor de Teste",
                "anexo", java.util.Base64.getEncoder().encodeToString(anexo)))
                .put(prefixo + "/cargas/{carga}/comprovantes/{pedido}", carga, pedido).then().statusCode(200);
        var detalhe = given().auth().oauth2(token).get(pedidoPortal).then().statusCode(200)
                .body("pedido.rastreio", equalTo("TST-0037")).body("pedido.comprovante", equalTo(true)).extract().jsonPath();
        assertEquals(java.util.Arrays.toString(anexo), java.util.Arrays.toString(given().auth().oauth2(token)
                .get(pedidoPortal + "/comprovante").then().statusCode(200).contentType("application/pdf")
                .header("Content-Disposition", containsString("attachment")).extract().asByteArray()));
        given().auth().oauth2(outroToken).get(pedidoPortal + "/comprovante").then().statusCode(404);
        int produto = detalhe.getInt("itens[0].produtoId");
        String devolucao = pedidoPortal + "/devolucoes";
        var itens = List.of(Map.of("produtoId", produto, "quantidade", 1));
        var dados = Map.of("motivo", "Produto devolvido", "itens", itens);
        int solicitacao = api(token, dados).post(devolucao).then().statusCode(200)
                .body("estado", equalTo("SOLICITADA")).extract().path("id");
        api(token, dados).post(devolucao).then().statusCode(409);
        String interna = prefixo + "/retornos/solicitacoes/" + solicitacao;
        api(loja.token(), Map.of("aprovada", true)).put(interna + "/decisao").then().statusCode(204);
        api(loja.token(), Map.of("itens", itens)).put(interna + "/recebimento").then().statusCode(204);
        given().auth().oauth2(loja.token()).get(prefixo + "/retornos").then().statusCode(200)
                .body("solicitacaoId", hasItem(solicitacao)).body("estado", hasItem("QUARENTENA"));
        given().auth().oauth2(token).get(pedidoPortal).then().statusCode(200)
                .body("devolucoes[0].estado", equalTo("RECEBIDA"));
        given().auth().oauth2(loja.token()).delete(gestao).then().statusCode(204);
        given().auth().oauth2(token).get(portal).then().statusCode(401);
    }

    @Test
    void metasSaoMensaisIsoladasEEditadasPelaSupervisao() {
        var loja = unidade(TipoArmazem.LOJA);
        var outra = unidade(TipoArmazem.LOJA);
        String operador = operador(loja, false);
        String delegado = operador(loja, true);
        String meta = "/api/dashboard/metas/RECEBIMENTO";
        String mes = YearMonth.from(HorarioOperacional.hoje()).toString();
        dadosMeta(operador, 40, 0).queryParam("mes", mes).put(meta).then().statusCode(403);
        dadosMeta(loja.token(), 40, 0).queryParam("mes", mes).put(meta).then().statusCode(200)
                .body("meta.versao", equalTo(1)).body("podeEditar", equalTo(true));
        given().auth().oauth2(operador).queryParam("mes", mes).get(meta).then().statusCode(200)
                .body("meta.versao", equalTo(1)).body("podeEditar", equalTo(false));
        dadosMeta(delegado, 45, 1).queryParam("mes", mes).put(meta).then().statusCode(200)
                .body("meta.versao", equalTo(2)).body("podeEditar", equalTo(true));
        dadosMeta(loja.token(), 60, 1).queryParam("mes", mes).put(meta).then().statusCode(409);
        given().auth().oauth2(outra.token()).queryParam("mes", mes).get(meta).then().statusCode(200)
                .body("meta", nullValue());
        given().auth().oauth2(loja.token()).queryParam("mes", YearMonth.parse(mes).minusMonths(1).toString())
                .get(meta).then().statusCode(200).body("meta", nullValue());
        String passado = YearMonth.parse(mes).minusMonths(1).toString();
        dadosMeta(loja.token(), 20, 0).queryParam("mes", passado).put(meta).then().statusCode(200).body("podeFechar", equalTo(true));
        api(operador, Map.of("versao", 1, "justificativa", "Teste")).queryParam("mes", passado)
                .put(meta + "/fechamento").then().statusCode(403);
        api(delegado, Map.of("versao", 1)).queryParam("mes", passado).put(meta + "/fechamento").then().statusCode(422);
        api(delegado, Map.of("versao", 1, "justificativa", "Operação em implantação")).queryParam("mes", passado)
                .put(meta + "/fechamento").then().statusCode(200).body("podeEditar", equalTo(false))
                .body("fechamento.justificativa", equalTo("Operação em implantação"));
        dadosMeta(loja.token(), 30, 2).queryParam("mes", passado).put(meta).then().statusCode(409);
        given().auth().oauth2(operador).queryParam("mes", mes).get(meta).then().statusCode(200)
                .body("comparacao[0].mes", equalTo(passado));
        given().auth().oauth2(loja.token()).queryParam("mes", "2026-13").get(meta).then().statusCode(422);
        for (String area : List.of("PEDIDOS", "SEPARACAO", "CONFERENCIA", "EXPEDICAO", "ESTOQUE", "FINANCEIRO")) {
            given().auth().oauth2(loja.token()).get("/api/dashboard/metas/" + area).then().statusCode(200)
                    .body("dias", empty());
        }
    }

    @Test
    void personalizaMenuApenasComSenhaDoTitular() {
        String senha = "Senha-teste-" + UUID.randomUUID();
        var loja = unidade(TipoArmazem.LOJA, senhas.gerarHash(senha));
        var outra = unidade(TipoArmazem.LOJA);
        String delegado = operador(loja, true);
        String slug = given().auth().oauth2(loja.token()).get("/api/auth/eu").then().statusCode(200).extract().path("armazemSlug");
        String menu = "/api/" + slug + "/menu";
        api(delegado, Map.of("senha", senha)).post(menu + "/autorizar").then().statusCode(403);
        api(loja.token(), Map.of("senha", "errada")).post(menu + "/autorizar").then().statusCode(403);
        String codigo = api(loja.token(), Map.of("senha", senha)).post(menu + "/autorizar")
                .then().statusCode(200).header("Cache-Control", "no-store").extract().path("codigo");
        var preferencias = Map.of("grupos", List.of(Map.of("nome", "Prioridades", "rotas", List.of("/pedidos"))),
                "atalhos", List.of("/pedidos"), "ocultas", List.of("/estoque"));
        api(loja.token(), Map.of("codigo", UUID.randomUUID(), "versao", 0, "preferencias", preferencias))
                .put(menu).then().statusCode(403);
        api(loja.token(), Map.of("codigo", codigo, "versao", 0, "preferencias", preferencias))
                .put(menu).then().statusCode(200).body("versao", equalTo(1));
        given().auth().oauth2(delegado).get(menu).then().statusCode(200)
                .body("preferencias.grupos[0].nome", equalTo("Prioridades"));
        given().auth().oauth2(outra.token()).get("/api/menu").then().statusCode(200).body("versao", equalTo(0));
    }

    @Test
    void demonstraOperacaoCompletaEmUnidadeIsolada() {
        var real = unidade(TipoArmazem.ARMAZEM);
        String master = QuarkusTransaction.requiringNew().call(() -> jwt.emitirMasterVerificado(em.createQuery(
                "from Usuario where perfil = :perfil and ativo = true", Usuario.class)
                .setParameter("perfil", PerfilUsuario.MASTER).setMaxResults(1).getSingleResult()).token());
        given().auth().oauth2(real.token()).get("/api/demonstracao").then().statusCode(403);
        var demo = given().auth().oauth2(master).post("/api/admin/armazens/demonstracao")
                .then().statusCode(201).body("unidade.demonstracao", equalTo(true)).extract().jsonPath();
        int id = demo.getInt("unidade.id");
        api(master, Map.of("origemId", real.id(), "destinoId", id, "ativo", true))
                .put("/api/admin/transferencias/vinculos").then().statusCode(409);
        String base = "/api/" + demo.getString("unidade.slug");
        String temporario = given().contentType(ContentType.JSON)
                .body(Map.of("login", demo.getString("acesso.login"), "senha", demo.getString("acesso.senhaTemporaria")))
                .post(base + "/auth/login").then().statusCode(200).body("usuario.trocaSenhaObrigatoria", equalTo(true))
                .extract().path("token");
        String supervisor = api(temporario, Map.of("novaSenha", "Senha-demo-QA-" + UUID.randomUUID()))
                .post(base + "/auth/alterar-senha").then().statusCode(200).extract().path("token");
        given().auth().oauth2(supervisor).get(base + "/integracoes/credenciais").then().statusCode(403);
        var cenario = given().auth().oauth2(supervisor).post(base + "/demonstracao/cenario")
                .then().statusCode(200).body("cenario.recebimentoStatus", equalTo("RASCUNHO"))
                .body("cenario.pedidoStatus", equalTo("RESERVADO")).extract().jsonPath();
        int pedido = cenario.getInt("cenario.pedidoId");
        int nota = cenario.getInt("cenario.recebimentoId");
        String ean = cenario.getString("cenario.ean");
        int endereco = Integer.parseInt(cenario.getString("cenario.etiquetaEndereco").substring(1));
        given().auth().oauth2(supervisor).post(base + "/demonstracao/cenario").then().statusCode(200)
                .body("cenario.pedidoId", equalTo(pedido)).body("cenario.recebimentoId", equalTo(nota));
        given().auth().oauth2(real.token()).get("/api/pedidos/{id}", pedido).then().statusCode(404);
        for (int i = 0; i < 6; i++) {
            api(supervisor, Map.of("ean13", ean, "variacao", 1))
                    .post(base + "/recebimentos/{id}/coletor/conferir", nota).then().statusCode(200);
        }
        given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .post(base + "/recebimentos/{id}/coletor/concluir", nota).then().statusCode(200);
        String separacao = base + "/expedicoes/coletor/separacao/" + pedido;
        for (int i = 0; i < 3; i++) {
            api(supervisor, Map.of("codigo", ean, "enderecoId", endereco)).post(separacao + "/ler").then().statusCode(200);
        }
        given().auth().oauth2(supervisor).contentType(ContentType.JSON).post(separacao + "/concluir").then().statusCode(204);
        String checkout = base + "/expedicoes/checkout/" + pedido;
        var volume = api(supervisor, Map.of()).post(checkout + "/volumes").then().statusCode(200).extract().jsonPath();
        String etiqueta = volume.getString("volumes[0].codigo");
        api(supervisor, Map.of("codigo", ean, "embalagens", 3))
                .post(checkout + "/volumes/{volume}/itens", volume.getInt("volumes[0].id")).then().statusCode(200);
        int expedicao = given().auth().oauth2(supervisor).contentType(ContentType.JSON).post(checkout + "/concluir")
                .then().statusCode(200).extract().path("expedicaoId");
        String saida = base + "/expedicoes/coletor/expedicao/" + expedicao;
        api(supervisor, Map.of("codigo", etiqueta)).post(saida + "/ler").then().statusCode(200);
        given().auth().oauth2(supervisor).contentType(ContentType.JSON).post(saida + "/concluir").then().statusCode(204);
        int carga = api(supervisor, Map.of("transportadora", "Transportadora Fictícia", "expedicoes", List.of(expedicao)))
                .post(base + "/cargas").then().statusCode(200).extract().as(Integer.class);
        String detalhes = base + "/cargas/" + carga;
        api(supervisor, Map.of("codigo", etiqueta)).post(detalhes + "/carregamento/ler").then().statusCode(200);
        given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .post(detalhes + "/carregamento/concluir").then().statusCode(200);
        api(supervisor, Map.of("evento", "COLETA")).post(detalhes + "/eventos").then().statusCode(200);
        api(supervisor, Map.of("evento", "ENTREGA")).post(detalhes + "/eventos").then().statusCode(200);
        given().auth().oauth2(supervisor).get(base + "/demonstracao").then().statusCode(200)
                .body("cenario.recebimentoStatus", equalTo("CONFIRMADO")).body("cenario.cargaEstado", equalTo("ENTREGUE"));
    }

    @Test
    void chaveDeIntegracaoValidaSlugEDocumentacaoDaUnidade() {
        var unidade = unidade(TipoArmazem.LOJA);
        String slug = given().auth().oauth2(unidade.token()).get("/api/auth/eu")
                .then().statusCode(200).extract().path("armazemSlug");
        String rota = "/api/" + slug + "/integracoes/v1";
        String token = chave(unidade, List.of("ESTOQUE_LEITURA")).getString("token");
        String sku = produto(unidade);
        given().auth().oauth2(token).queryParam("codigoProduto", sku).get(rota + "/estoque")
                .then().statusCode(200).body("[0].codigo", equalTo(sku));
        given().auth().oauth2(token).get("/api/outra-unidade/integracoes/v1/estoque").then().statusCode(403);
        given().get(rota + "/swagger.json").then().statusCode(200).body("servers[0].url", equalTo(rota));
        given().auth().oauth2(unidade.token()).get("/api/" + slug + "/integracoes/logs").then().statusCode(200)
                .body("[0].endpoint", equalTo(rota + "/estoque"));
        given().auth().oauth2(token).get(API + "/estoque").then().statusCode(200);
    }

    @Test
    void recebeOperacoesDaLojaSemDuplicarMovimentosEIsolaOsLogs() {
        var loja = unidade(TipoArmazem.LOJA);
        var outra = unidade(TipoArmazem.LOJA);
        var credencial = chave(loja, TODOS);
        String token = credencial.getString("token");
        String chaveId = credencial.getString("credencial.id");
        String tokenOutra = chave(outra, List.of("PEDIDOS", "ESTOQUE_LEITURA")).getString("token");
        String sku = produto(loja);
        String senhaSaida = "senha-sintetica-ERP";

        given().auth().oauth2(loja.token()).contentType(ContentType.JSON).body(Map.of(
                "nome", "ERP de teste", "url", "https://example.com/webhook", "metodo", "POST",
                "contentType", "application/json", "autenticacao", "BASIC", "usuario", "wms",
                "segredo", senhaSaida, "eventos", List.of("PEDIDO_CRIADO", "EXPEDICAO_CONFIRMADA"), "ativo", true))
                .post(CONFIG + "/destinos").then().statusCode(201).body("segredoConfigurado", equalTo(true))
                .body("$", not(hasKey("segredo")));
        given().auth().oauth2(loja.token()).get(CONFIG + "/destinos").then().statusCode(200)
                .body("[0].url", equalTo("https://example.com/webhook")).body("[0]", not(hasKey("segredo")));

        api(token, Map.of("codigoProduto", sku, "quantidade", 6, "motivo", "Inventário externo"))
                .post(API + "/ajustes-estoque").then().statusCode(201).body("quantidadeContada", equalTo(6))
                .body("aprovadoEm", notNullValue());
        Map<String, Object> pedido = Map.of("tipo", "FISICO", "numeroExterno", "ERP-42", "canalOperacional", "BALCAO",
                "itens", List.of(Map.of("codigoProduto", sku, "quantidade", 2)));
        String idempotencia = UUID.randomUUID().toString();
        int pedidoId = api(token, pedido, idempotencia).post(API + "/pedidos").then().statusCode(201)
                .body("status", equalTo("BAIXADO")).extract().path("id");
        api(token, pedido, idempotencia).post(API + "/pedidos").then().statusCode(201).body("id", equalTo(pedidoId));
        api(token, Map.of("tipo", "FISICO"), idempotencia).post(API + "/pedidos").then().statusCode(409);
        api(token, Map.of()).post(API + "/pedidos/{id}/confirmar", pedidoId).then().statusCode(200)
                .body("confirmadoIntegracaoEm", notNullValue());
        given().auth().oauth2(tokenOutra).get(API + "/pedidos/{id}", pedidoId).then().statusCode(404);
        given().auth().oauth2(loja.token()).get(API + "/pedidos/{id}", pedidoId).then().statusCode(401);
        given().auth().oauth2(token).get("/api/pedidos/{id}", pedidoId).then().statusCode(401);
        given().auth().oauth2(tokenOutra).get(API + "/movimentacoes").then().statusCode(200).body("size()", equalTo(0));
        api(tokenOutra, Map.of()).post(API + "/ajustes-estoque").then().statusCode(403);

        int recebimento = api(token, Map.of("fornecedor", "Fornecedor QA", "notaFiscal", "0001",
                "itens", List.of(Map.of("codigoProduto", sku, "quantidade", 2, "custoUnitario", 12.50))))
                .post(API + "/recebimentos").then().statusCode(201).body("status", equalTo("RASCUNHO")).extract().path("id");
        api(token, Map.of()).post(API + "/recebimentos/{id}/confirmar", recebimento).then().statusCode(200)
                .body("status", equalTo("CONFIRMADO"));
        int expedicao = api(token, Map.of("pedidoId", pedidoId)).post(API + "/expedicoes")
                .then().statusCode(201).extract().path("id");
        given().auth().oauth2(token).get(API + "/pedidos/{id}/expedicao", pedidoId)
                .then().statusCode(200).body("id", equalTo(expedicao));
        api(token, Map.of()).post(API + "/expedicoes/{id}/confirmar", expedicao)
                .then().statusCode(200).body("status", equalTo("EXPEDIDO"));
        given().auth().oauth2(token).queryParam("codigoProduto", sku).get(API + "/estoque")
                .then().statusCode(200).body("[0].saldoFisico", equalTo(6));
        given().auth().oauth2(token).get(API + "/inventarios").then().statusCode(200)
                .body("[0].quantidadeContada", equalTo(6));

        api(token, Map.of("token", "segredo-enviado-no-payload")).post(API + "/pedidos").then().statusCode(422);
        int log = given().auth().oauth2(loja.token()).queryParam("direcao", "ENTRADA").get(CONFIG + "/logs")
                .then().statusCode(200).body("[0].status", equalTo(422)).extract().path("[0].id");
        given().auth().oauth2(loja.token()).get(CONFIG + "/logs/{id}", log).then().statusCode(200)
                .body("payload", allOf(containsString("[oculto]"), not(containsString("segredo-enviado-no-payload"))))
                .body("resposta", containsString("422"));
        given().auth().oauth2(outra.token()).get(CONFIG + "/logs/{id}", log).then().statusCode(404);
        assertEquals(2L, entregas(loja.id()));
        assertEquals(0L, entregas(outra.id()));

        given().auth().oauth2(loja.token()).post(CONFIG + "/credenciais/{id}/revogar", chaveId).then().statusCode(204);
        given().auth().oauth2(token).get(API + "/estoque").then().statusCode(401);
    }

    @Test
    void excluiDestinoSomenteDaPropriaUnidadeELiberaONome() {
        var loja = unidade(TipoArmazem.LOJA);
        var outra = unidade(TipoArmazem.LOJA);
        String rota = CONFIG + "/destinos";
        var dados = Map.of("nome", "ERP QA", "url", "https://example.com/webhook", "metodo", "POST",
                "contentType", "application/json", "autenticacao", "BEARER", "segredo", "token-de-teste",
                "eventos", List.of("PEDIDO_CRIADO"), "ativo", true);
        int id = given().auth().oauth2(loja.token()).contentType(ContentType.JSON).body(dados)
                .post(rota).then().statusCode(201).extract().path("id");

        given().auth().oauth2(outra.token()).delete(rota + "/{id}", id).then().statusCode(404);
        given().auth().oauth2(loja.token()).get(rota).then().statusCode(200).body("[0].id", equalTo(id));
        given().auth().oauth2(loja.token()).delete(rota + "/{id}", id).then().statusCode(204);
        given().auth().oauth2(loja.token()).delete(rota + "/{id}", id).then().statusCode(204);
        given().auth().oauth2(loja.token()).get(rota).then().statusCode(200).body("size()", equalTo(0));
        given().auth().oauth2(loja.token()).contentType(ContentType.JSON).body(dados)
                .put(rota + "/{id}", id).then().statusCode(404);
        given().auth().oauth2(loja.token()).contentType(ContentType.JSON).body(dados)
                .post(rota).then().statusCode(201).body("id", not(equalTo(id)));
    }

    @Test
    void registraFaturamentoNoArmazemESegueAsConferenciasObrigatorias() {
        var armazem = unidade(TipoArmazem.ARMAZEM);
        String token = chave(armazem, TODOS).getString("token");
        String sku = produto(armazem);
        api(token, Map.of("codigoProduto", sku, "quantidade", 8, "motivo", "Contagem QA"))
                .post(API + "/ajustes-estoque").then().statusCode(201);
        var itens = List.of(Map.of("codigoProduto", sku, "quantidade", 1, "custoUnitario", 10));
        int recebimento = api(token, Map.of("fornecedor", "Fornecedor QA", "notaFiscal", "0002", "itens", itens))
                .post(API + "/recebimentos").then().statusCode(201).body("conferenciaObrigatoria", equalTo(true)).extract().path("id");
        api(token, Map.of()).post(API + "/recebimentos/{id}/confirmar", recebimento).then().statusCode(409);
        int pedido = api(token, Map.of("tipo", "VIRTUAL", "itens", itens))
                .post(API + "/pedidos").then().statusCode(201).body("status", equalTo("RESERVADO")).extract().path("id");
        int expedicao = api(token, Map.of("pedidoId", pedido)).post(API + "/expedicoes")
                .then().statusCode(201).extract().path("id");
        String chave = "35260112345678000155550010000000111000000110";
        var nota = Map.of("numero", "11", "serie", "1", "chaveAcesso", chave);
        api(token, nota).post(API + "/expedicoes/{id}/faturamento", expedicao)
                .then().statusCode(200).body("faturamento.chaveAcesso", equalTo(chave));
        given().auth().oauth2(armazem.token()).get("/api/expedicoes/{id}", expedicao).then().statusCode(200)
                .body("faturamento.numero", equalTo("11"));
        api(token, Map.of()).post(API + "/expedicoes/{id}/confirmar", expedicao).then().statusCode(409);
    }

    private Unidade unidade(TipoArmazem tipo) {
        return unidade(tipo, "fixture-descartavel");
    }

    private Unidade unidade(TipoArmazem tipo, String senhaHash) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var unidade = new Armazem();
            unidade.tipo = tipo;
            unidade.tipoDocumento = TipoDocumento.CPF;
            unidade.documento = "%011d".formatted(ThreadLocalRandom.current().nextLong(100_000_000_000L));
            unidade.nome = "Integrações QA";
            unidade.cep = "00000000";
            unidade.logradouro = unidade.bairro = unidade.cidade = "QA";
            unidade.numero = "1";
            unidade.uf = "SP";
            unidade.criadoEm = LocalDateTime.now();
            em.persist(unidade);
            var supervisor = new Usuario();
            supervisor.armazem = unidade;
            supervisor.nome = "Supervisor QA";
            supervisor.login = "qa-integracao-" + UUID.randomUUID();
            supervisor.perfil = PerfilUsuario.SUPERVISOR;
            supervisor.senhaHash = senhaHash;
            supervisor.criadoEm = LocalDateTime.now();
            em.persist(supervisor);
            return new Unidade(unidade.id, jwt.emitir(supervisor).token());
        });
    }

    private String operador(Unidade unidade, boolean delegado) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var operador = new Usuario();
            operador.armazem = em.getReference(Armazem.class, unidade.id());
            operador.nome = "Operador QA";
            operador.login = "qa-metas-" + UUID.randomUUID();
            operador.perfil = PerfilUsuario.OPERADOR;
            operador.gerenciaUsuarios = delegado;
            operador.senhaHash = "fixture-descartavel";
            operador.criadoEm = LocalDateTime.now();
            em.persist(operador);
            return jwt.emitir(operador).token();
        });
    }

    private static RequestSpecification dadosMeta(String token, int objetivo, long versao) {
        return given().auth().oauth2(token).contentType(ContentType.JSON)
                .body(Map.of("objetivo", objetivo, "versao", versao));
    }

    private static io.restassured.path.json.JsonPath chave(Unidade unidade, List<String> escopos) {
        return given().auth().oauth2(unidade.token()).contentType(ContentType.JSON)
                .body(Map.of("nome", "ERP QA", "escopos", escopos)).post(CONFIG + "/credenciais").then().statusCode(201)
                .extract().jsonPath();
    }

    private static String produto(Unidade unidade) {
        String sufixo = UUID.randomUUID().toString().substring(0, 6);
        int medida = given().auth().oauth2(unidade.token()).contentType(ContentType.JSON)
                .body(Map.of("sigla", "U" + sufixo, "descricao", "Unidade"))
                .post("/api/unidades").then().statusCode(201).extract().path("id");
        return given().auth().oauth2(unidade.token()).contentType(ContentType.JSON)
                .body(Map.of("codigo", "PROD-QA-" + sufixo, "nome", "Produto QA", "unidadeMedidaId", medida))
                .post("/api/produtos").then().statusCode(201).extract().path("codigo");
    }

    private static RequestSpecification api(String token, Map<String, ?> dados) {
        return api(token, dados, UUID.randomUUID().toString());
    }

    private static RequestSpecification api(String token, Map<String, ?> dados, String chave) {
        return given().auth().oauth2(token).contentType(ContentType.JSON).header("Idempotency-Key", chave).body(dados);
    }

    private long entregas(long unidade) {
        return QuarkusTransaction.requiringNew().call(() -> {
            em.createNativeQuery("select public.wms_definir_unidade(?1)").setParameter(1, unidade).getSingleResult();
            return ((Number) em.createNativeQuery("select count(*) from public.integracao_entrega where estado = 'PENDENTE'")
                    .getSingleResult()).longValue();
        });
    }
}
