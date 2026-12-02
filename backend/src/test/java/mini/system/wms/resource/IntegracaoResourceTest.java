package mini.system.wms.resource;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDateTime;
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
        int pedido = api(token, Map.of("tipo", "FISICO", "canalOperacional", "BALCAO", "clienteId", id, "itens", itens))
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
        given().auth().oauth2(loja.token()).contentType(ContentType.JSON)
                .body(Map.of("transportadoraId", id, "expedicoes", List.of(expedicao))).post("/api/" + slug + "/cargas")
                .then().statusCode(200);
        alteracao.put("ativo", false);
        api(token, alteracao).put(api + "/dados-mestres/{id}", id).then().statusCode(200);
        given().auth().oauth2(leitura).get(api + "/dados-mestres/{id}", id).then().statusCode(200).body("ativo", equalTo(false));
        given().auth().oauth2(token).get(api + "/pedidos/{id}", pedido).then().statusCode(200)
                .body("cliente", equalTo("Parceiro QA"));
        api(token, Map.of("tipo", "FISICO", "clienteId", id, "itens", itens)).post(api + "/pedidos").then().statusCode(409);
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
            supervisor.senhaHash = "fixture-descartavel";
            supervisor.criadoEm = LocalDateTime.now();
            em.persist(supervisor);
            return new Unidade(unidade.id, jwt.emitir(supervisor).token());
        });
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
