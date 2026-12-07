package mini.system.wms.resource;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

import java.time.LocalDateTime;
import java.time.Instant;
import java.nio.ByteBuffer;
import java.util.Locale;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import io.restassured.http.ContentType;
import mini.system.wms.entity.Armazem;
import mini.system.wms.entity.MasterMfa;
import mini.system.wms.entity.Usuario;
import mini.system.wms.entity.enums.PerfilUsuario;
import mini.system.wms.entity.enums.TipoArmazem;
import mini.system.wms.entity.enums.TipoDocumento;
import mini.system.wms.repository.ArmazemRepository;
import mini.system.wms.repository.UsuarioRepository;
import mini.system.wms.security.JwtService;
import mini.system.wms.security.SenhaService;
import mini.system.wms.security.Totp;
import mini.system.wms.service.ArmazemService;
import mini.system.wms.util.HorarioOperacional;

@QuarkusTest
@TestProfile(IsolamentoArmazemResourceTest.Autenticado.class)
@EnabledIfEnvironmentVariable(named = "WMS_TESTE_UNIDADE_COM_PRODUTOS", matches = "[0-9]+")
@EnabledIfEnvironmentVariable(named = "WMS_TESTE_OUTRA_UNIDADE", matches = "[0-9]+")
class IsolamentoArmazemResourceTest {

    public static class Autenticado implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("wms.security.enabled", "true", "quarkus.hibernate-orm.database.generation", "none");
        }
    }

    @Inject
    UsuarioRepository usuarios;

    @Inject
    JwtService jwt;

    @Inject
    ArmazemRepository armazens;

    @Inject
    ArmazemService armazemService;

    @Inject
    SenhaService senhas;

    @Inject
    EntityManager em;

    @Inject
    Totp totp;

    @Test
    @EnabledIfEnvironmentVariable(named = "WMS_TESTE_MVP_DESCARTAVEL", matches = "true")
    void slugConfereLoginSessaoEIsolamentoDaUnidade() {
        String sufixo = UUID.randomUUID().toString().substring(0, 8);
        String login = "slug-qa-" + sufixo;
        String senha = senhas.gerarTemporaria();
        String slug = "loja-sao-paulo-" + sufixo;
        String master = QuarkusTransaction.requiringNew().call(() -> jwt.emitirMasterVerificado(usuarios
                .find("perfil", PerfilUsuario.MASTER).firstResultOptional().orElseThrow()).token());
        var cadastro = new java.util.HashMap<String, Object>(Map.ofEntries(
                Map.entry("tipo", "LOJA"), Map.entry("tipoDocumento", "CPF"), Map.entry("documento", cpfDeTeste()),
                Map.entry("nome", "Loja de Teste"), Map.entry("logradouro", "Rua de Teste"), Map.entry("numero", "1"),
                Map.entry("bairro", "Centro"), Map.entry("cidade", "São Paulo"), Map.entry("uf", "SP"),
                Map.entry("cep", "12345678"), Map.entry("slug", "Loja São Paulo " + sufixo),
                Map.entry("supervisor", Map.of("nome", "Supervisor de Teste", "login", login, "senha", senha))));
        int id = given().auth().oauth2(master).contentType(ContentType.JSON).body(cadastro).post("/api/admin/armazens")
                .then().statusCode(201).body("slug", equalTo(slug)).extract().path("id");
        try {
            cadastro.put("slug", "outro-" + sufixo);
            given().auth().oauth2(master).contentType(ContentType.JSON).body(cadastro)
                    .put("/api/admin/armazens/{id}", id).then().statusCode(409);
            cadastro.remove("slug");
            cadastro.put("nome", "Novo nome da loja");
            given().auth().oauth2(master).contentType(ContentType.JSON).body(cadastro)
                    .put("/api/admin/armazens/{id}", id).then().statusCode(200).body("slug", equalTo(slug));
            cadastro.put("documento", cpfDeTeste());
            cadastro.put("supervisor", Map.of("nome", "Outro Supervisor", "login", login + "-outro", "senha", senha));
            cadastro.put("slug", slug);
            given().auth().oauth2(master).contentType(ContentType.JSON).body(cadastro)
                    .post("/api/admin/armazens").then().statusCode(409);
            cadastro.put("slug", "admin");
            given().auth().oauth2(master).contentType(ContentType.JSON).body(cadastro)
                    .post("/api/admin/armazens").then().statusCode(422);
            var credenciais = Map.of("login", login, "senha", senha);
            String acesso = "/api/" + slug;
            given().contentType(ContentType.JSON).body(credenciais)
                    .post("/api/outra-unidade/auth/login").then().statusCode(401);
            String token = given().contentType(ContentType.JSON).body(credenciais)
                    .post(acesso + "/auth/login").then().statusCode(200)
                    .body("usuario.armazemSlug", equalTo(slug)).extract().path("token");
            given().auth().oauth2(token).get(acesso + "/auth/eu").then().statusCode(200)
                    .body("armazemSlug", equalTo(slug));
            given().auth().oauth2(token).queryParam("pagina", -1).get(acesso + "/inventarios")
                    .then().statusCode(422).body("path", equalTo(acesso + "/inventarios"));
            given().auth().oauth2(token).get(acesso + "/produtos").then().statusCode(200);
            given().get(acesso + "/produtos").then().statusCode(401);
            given().auth().oauth2(token).get("/api/outra-unidade/produtos").then().statusCode(403);
            given().auth().oauth2(token).get(acesso + "/admin/armazens").then().statusCode(404);
            given().contentType(ContentType.JSON).body(credenciais).post(acesso + "/auth/admin/login")
                    .then().statusCode(404);
        } finally {
            armazemService.excluir((long) id);
            limparAuditoria((long) id);
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "WMS_TESTE_MVP_DESCARTAVEL", matches = "true")
    void checkoutVemAtivoNoArmazemESegueEstrategiaDaLoja() {
        String armazem = tokenDeTeste("WMS_TESTE_UNIDADE_COM_PRODUTOS");
        String loja = tokenDeTeste("WMS_TESTE_OUTRA_UNIDADE");
        String status = "/api/expedicoes/coletor/status";
        String estrategia = "/api/estrategias/expedicao";
        given().auth().oauth2(armazem).get(status).then().statusCode(200).body("checkoutAtivo", equalTo(true));
        given().auth().oauth2(armazem).contentType(ContentType.JSON).body(Map.of("checkoutAtivo", false))
                .put(estrategia).then().statusCode(200).body("checkoutAtivo", equalTo(true));
        given().auth().oauth2(loja).get(status).then().statusCode(200).body("checkoutAtivo", equalTo(false));
        try {
            given().auth().oauth2(loja).contentType(ContentType.JSON).body(Map.of("checkoutAtivo", true))
                    .put(estrategia).then().statusCode(200).body("checkoutAtivo", equalTo(true));
            given().auth().oauth2(loja).get(status).then().statusCode(200)
                    .body("ativo", equalTo(true)).body("checkoutDisponivel", equalTo(true));
            given().auth().oauth2(loja).get("/api/estrategias/historico").then().statusCode(200)
                    .body("[0].atual.fluxoSaida", equalTo("CHECKOUT_VOLUMES"));
            given().auth().oauth2(armazem).get("/api/estrategias/historico").then().statusCode(200)
                    .body("size()", equalTo(0));
            String login = "consulta-estrategia-" + UUID.randomUUID();
            String temporaria = given().auth().oauth2(loja).contentType(ContentType.JSON)
                    .body(Map.of("nome", "Operador", "login", login, "permissoesTelas", List.of("ESTRATEGIAS")))
                    .post("/api/usuarios").then().statusCode(201).extract().path("senhaTemporaria");
            String consulta = completarTrocaSenha(login, temporaria, senhas.gerarTemporaria() + "!");
            given().auth().oauth2(consulta).get(estrategia).then().statusCode(200);
            given().auth().oauth2(consulta).contentType(ContentType.JSON).body(Map.of("fluxoSaida", "BALCAO"))
                    .put(estrategia).then().statusCode(403);
        } finally {
            given().auth().oauth2(loja).contentType(ContentType.JSON).body(Map.of("checkoutAtivo", false))
                    .put(estrategia).then().statusCode(200);
        }
    }

    @Test
    void limitaListagemEConsultaPorIdAUnidadeAutenticada() {
        String proprietario = tokenDeTeste("WMS_TESTE_UNIDADE_COM_PRODUTOS");
        String outraUnidade = tokenDeTeste("WMS_TESTE_OUTRA_UNIDADE");

        int produto = given().auth().oauth2(proprietario)
                .get("/api/produtos").then().statusCode(200)
                .body("size()", greaterThan(0)).extract().path("[0].id");

        given().auth().oauth2(outraUnidade)
                .get("/api/produtos").then().statusCode(200).body("id", not(hasItem(produto)));
        given().auth().oauth2(outraUnidade)
                .get("/api/produtos/{id}", produto).then().statusCode(404);
        given().auth().oauth2(proprietario)
                .get("/api/produtos/{id}", produto).then().statusCode(200).body("id", equalTo(produto));
        given().get("/api/produtos").then().statusCode(401);
        given().auth().oauth2(proprietario).queryParam("status", "RESERVADO").get("/api/pedidos")
                .then().statusCode(200).body("status", everyItem(equalTo("RESERVADO")));
    }

    @Test
    void supervisorDelegaGestaoSoNaPropriaUnidadeEOperadorRecebeAdvertencia() {
        String titular = "teste-titular-" + UUID.randomUUID();
        String senhaTitular = senhas.gerarTemporaria();
        String maria = "teste-delegada-" + UUID.randomUUID();
        String operador = "teste-comum-" + UUID.randomUUID();
        String titularExterno = "teste-externo-" + UUID.randomUUID();
        String operadorExterno = "teste-outra-unidade-" + UUID.randomUUID();
        String senhaExterna = senhas.gerarTemporaria();
        Long unidade = criarSupervisorDeTeste(titular, senhaTitular);
        Long outraUnidade = criarSupervisorDeTeste(titularExterno, senhaExterna);
        try {
            criarOperadorLocal(autenticar(titularExterno, senhaExterna, 200, false), operadorExterno, false);
            String tokenTitular = autenticar(titular, senhaTitular, 200, false);
            int titularId = given().auth().oauth2(tokenTitular).get("/api/usuarios").then().statusCode(200)
                    .body("login", hasItem(titular)).body("login", not(hasItem(titularExterno)))
                    .extract().path("find { it.perfil == 'SUPERVISOR' }.id");
            String senhaMaria = criarOperadorLocal(tokenTitular, maria, true);
            String tokenMaria = completarTrocaSenha(maria, senhaMaria, senhas.gerarTemporaria() + "!");
            given().auth().oauth2(tokenMaria).get("/api/admin/armazens").then().statusCode(403);
            given().auth().oauth2(tokenMaria).get("/api/usuarios").then().statusCode(200)
                    .body("login", hasItem(titular)).body("login", not(hasItem(titularExterno)));
            given().auth().oauth2(tokenMaria).contentType(ContentType.JSON)
                    .body(Map.of("nome", "Delegação não permitida", "login", operador, "gerenciaUsuarios", true))
                    .post("/api/usuarios").then().statusCode(403);
            given().auth().oauth2(tokenMaria).post("/api/usuarios/{id}/redefinir-senha", titularId).then().statusCode(404);

            String senhaOperador = criarOperadorLocal(tokenMaria, operador, false);
            String senhaDefinitiva = senhas.gerarTemporaria() + "!";
            String tokenOperador = completarTrocaSenha(operador, senhaOperador, senhaDefinitiva);
            given().auth().oauth2(tokenOperador).get("/api/usuarios").then().statusCode(403);

            int operadorId = given().auth().oauth2(tokenMaria).get("/api/usuarios").then().statusCode(200)
                    .extract().path("find { it.login == '" + operador + "' }.id");
            int idExterno = QuarkusTransaction.requiringNew().call(() -> usuarios.findByLogin(titularExterno)
                    .flatMap(t -> usuarios.findByLogin(operadorExterno)).orElseThrow().id.intValue());
            given().auth().oauth2(tokenMaria).post("/api/usuarios/{id}/redefinir-senha", idExterno).then().statusCode(404);
            given().auth().oauth2(tokenMaria).contentType(ContentType.JSON).body(Map.of("nome", "Nome editado", "login", operador))
                    .put("/api/usuarios/{id}", operadorId).then().statusCode(200).body("nome", equalTo("Nome editado"));
            given().auth().oauth2(tokenMaria).contentType(ContentType.JSON).body(Map.of("status", "SUSPENSO", "motivo", "Advertência de teste"))
                    .put("/api/usuarios/{id}/situacao", operadorId).then().statusCode(200).body("ativo", equalTo(false));
            given().auth().oauth2(tokenOperador).get("/api/produtos").then().statusCode(401);
            given().contentType(ContentType.JSON).body(Map.of("login", operador, "senha", senhaDefinitiva))
                    .post("/api/auth/login").then().statusCode(401)
                    .body("message", equalTo("Seu acesso foi suspenso. Motivo: Advertência de teste"));
            given().auth().oauth2(tokenMaria).contentType(ContentType.JSON).body(Map.of("status", "ATIVO"))
                    .put("/api/usuarios/{id}/situacao", operadorId).then().statusCode(200).body("ativo", equalTo(true));

            int mariaId = given().auth().oauth2(tokenTitular).get("/api/usuarios").then().statusCode(200)
                    .extract().path("find { it.login == '" + maria + "' }.id");
            given().auth().oauth2(tokenTitular).contentType(ContentType.JSON)
                    .body(Map.of("nome", "Maria", "login", maria, "gerenciaUsuarios", false))
                    .put("/api/usuarios/{id}", mariaId).then().statusCode(200).body("gerenciaUsuarios", equalTo(false));
            given().auth().oauth2(tokenMaria).get("/api/usuarios").then().statusCode(401);
        } finally {
            armazemService.excluir(unidade);
            armazemService.excluir(outraUnidade);
            limparAuditoria(unidade);
            limparAuditoria(outraUnidade);
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "WMS_TESTE_MVP_DESCARTAVEL", matches = "true")
    void centralDeAlertasAcompanhaPendenciasELeituraPorUsuario() {
        String supervisor = tokenDeTeste("WMS_TESTE_UNIDADE_COM_PRODUTOS");
        String outraUnidade = tokenDeTeste("WMS_TESTE_OUTRA_UNIDADE");
        String login = "alertas-" + UUID.randomUUID();
        String temporaria = given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .body(Map.of("nome", "Conferência de alertas", "login", login, "permissoesTelas", List.of("ALERTAS", "ESTOQUE")))
                .post("/api/usuarios").then().statusCode(201).extract().path("senhaTemporaria");
        String operador = completarTrocaSenha(login, temporaria, senhas.gerarTemporaria() + "!");
        int medida = given().auth().oauth2(supervisor).get("/api/unidades").then().statusCode(200).extract().path("[0].id");
        String codigo = "ALERTA-" + UUID.randomUUID().toString().substring(0, 8);
        int produto = given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .body(Map.of("codigo", codigo, "nome", codigo, "unidadeMedidaId", medida, "estoqueMinimo", 1))
                .post("/api/produtos").then().statusCode(201).extract().path("id");
        int contagem = given().auth().oauth2(operador).contentType(ContentType.JSON)
                .body(Map.of("produtoId", produto, "quantidade", 6, "motivo", "Contagem para regularização"))
                .post("/api/inventarios").then().statusCode(200).extract().path("id");
        given().auth().oauth2(operador).get("/api/inventarios/{id}", contagem).then().statusCode(200)
                .body("quantidadeContada", equalTo(6));
        given().auth().oauth2(outraUnidade).get("/api/inventarios/{id}", contagem).then().statusCode(404);

        liberarAtualizacaoDeAlertas();
        int alertaEstoque = idAlerta(supervisor, "ESTOQUE_BAIXO", produto);
        int alertaInventario = idAlerta(supervisor, "DIVERGENCIA_INVENTARIO", contagem);
        given().auth().oauth2(supervisor).get("/api/alertas/central/resumo").then().statusCode(200)
                .body("criticos", greaterThan(0)).body("atencao", greaterThan(0));
        given().auth().oauth2(outraUnidade).post("/api/alertas/central/{id}/marcar-lido", alertaEstoque)
                .then().statusCode(404);
        for (int tentativa = 0; tentativa < 2; tentativa++) {
            given().auth().oauth2(supervisor).post("/api/alertas/central/{id}/marcar-lido", alertaEstoque)
                    .then().statusCode(204);
        }
        String leitura = "alertas.find { it.id == " + alertaEstoque + " }.lido";
        given().auth().oauth2(supervisor).queryParam("estado", "CRITICOS").queryParam("tipo", "ESTOQUE_BAIXO")
                .get("/api/alertas/central").then().statusCode(200).body(leitura, equalTo(true));
        given().auth().oauth2(operador).queryParam("estado", "CRITICOS").queryParam("tipo", "ESTOQUE_BAIXO")
                .get("/api/alertas/central").then().statusCode(200).body(leitura, equalTo(false));

        given().auth().oauth2(supervisor).post("/api/inventarios/{id}/aprovar", contagem).then().statusCode(200);
        int pedido = given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .body(Map.of("tipo", "FISICO", "itens", List.of(Map.of("produtoId", produto, "quantidade", 2))))
                .post("/api/pedidos").then().statusCode(201).extract().path("id");
        QuarkusTransaction.requiringNew().run(() -> {
            definirUnidadeDosAlertas();
            em.createQuery("update Pedido set data = :data where id = :pedido")
                    .setParameter("data", HorarioOperacional.hoje().minusDays(366)).setParameter("pedido", (long) pedido)
                    .executeUpdate();
        });
        String divergencia = "/api/expedicoes/coletor/separacao/" + pedido + "/divergencia";
        given().auth().oauth2(supervisor).contentType(ContentType.JSON).body(Map.of("motivo", "Falta na separação"))
                .post(divergencia).then().statusCode(200);
        liberarAtualizacaoDeAlertas();
        int alertaAtraso = idAlerta(supervisor, "PEDIDO_ATRASADO", pedido);
        int alertaSeparacao = idAlerta(supervisor, "DIVERGENCIA_SEPARACAO", pedido);
        given().auth().oauth2(operador).queryParam("tipo", "DIVERGENCIA_SEPARACAO")
                .get("/api/alertas/central").then().statusCode(200).body("alertas.size()", equalTo(0));
        given().auth().oauth2(supervisor).get("/api/dashboard/pedidos/ATRASADOS").then().statusCode(200)
                .body("pedidos.id", hasItem(pedido));
        given().auth().oauth2(supervisor).queryParam("estado", "RESOLVIDOS")
                .get("/api/alertas/central").then().statusCode(200).body("alertas.id", hasItem(alertaEstoque))
                .body("alertas.id", hasItem(alertaInventario));

        given().auth().oauth2(supervisor).contentType(ContentType.JSON).body(Map.of("acao", "CANCELAR"))
                .post(divergencia + "/decidir").then().statusCode(204);
        liberarAtualizacaoDeAlertas();
        given().auth().oauth2(supervisor).queryParam("estado", "RESOLVIDOS")
                .get("/api/alertas/central").then().statusCode(200).body("alertas.id", hasItem(alertaAtraso))
                .body("alertas.id", hasItem(alertaSeparacao));
    }

    private int idAlerta(String token, String tipo, int destinoId) {
        return given().auth().oauth2(token).queryParam("tipo", tipo)
                .get("/api/alertas/central").then().statusCode(200)
                .extract().path("alertas.find { it.destinoId == " + destinoId + " }.id");
    }

    private void liberarAtualizacaoDeAlertas() {
        QuarkusTransaction.requiringNew().run(() -> {
            definirUnidadeDosAlertas();
            em.createNativeQuery("update alerta_operacional_atualizacao set atualizado_em = clock_timestamp() - interval '1 minute'")
                    .executeUpdate();
        });
    }

    private void definirUnidadeDosAlertas() {
        long unidade = Long.parseLong(System.getenv("WMS_TESTE_UNIDADE_COM_PRODUTOS"));
        em.createNativeQuery("select wms_definir_unidade(?1)").setParameter(1, unidade).getSingleResult();
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "WMS_TESTE_MVP_DESCARTAVEL", matches = "true")
    void transferenciaConfereNaUnidadeDeDestinoComRecebimentoParcial() {
        String origem = tokenDeTeste("WMS_TESTE_UNIDADE_COM_PRODUTOS");
        String destino = tokenDeTeste("WMS_TESTE_OUTRA_UNIDADE");
        long destinoId = habilitarTransferenciaEntreUnidades();
        String sku = "TR-" + UUID.randomUUID().toString().substring(0, 8);
        int origemProduto = criarProdutoTransferivel(origem, sku);
        int destinoProduto = criarProdutoTransferivel(destino, sku);
        int contagem = given().auth().oauth2(origem).contentType(ContentType.JSON)
                .body(Map.of("produtoId", origemProduto, "quantidade", 3, "motivo", "Estoque de teste"))
                .post("/api/inventarios").then().statusCode(200).extract().path("id");
        given().auth().oauth2(origem).post("/api/inventarios/{id}/aprovar", contagem).then().statusCode(200);
        given().auth().oauth2(origem).get("/api/transferencias/destinos").then().statusCode(200)
                .body("id", hasItem((int) destinoId));
        int id = given().auth().oauth2(origem).contentType(ContentType.JSON)
                .body(Map.of("destinoId", destinoId, "produtoId", origemProduto, "quantidade", 3))
                .post("/api/transferencias").then().statusCode(200).extract().as(Integer.class);
        given().auth().oauth2(origem).get("/api/produtos/{id}", origemProduto).then().statusCode(200)
                .body("saldoFisico", equalTo(0));
        String rota = "/api/transferencias/" + id + "/receber";
        given().auth().oauth2(origem).contentType(ContentType.JSON).body(Map.of("quantidade", 1))
                .post(rota).then().statusCode(404);
        String chave = UUID.randomUUID().toString();
        for (int tentativa = 0; tentativa < 2; tentativa++) {
            given().auth().oauth2(destino).contentType(ContentType.JSON).header("Idempotency-Key", chave)
                    .body(Map.of("quantidade", 1)).post(rota).then().statusCode(200);
        }
        given().auth().oauth2(destino).get("/api/produtos/{id}", destinoProduto).then().statusCode(200)
                .body("saldoFisico", equalTo(1));
        given().auth().oauth2(destino).contentType(ContentType.JSON).body(Map.of("quantidade", 2))
                .post(rota).then().statusCode(200);
        given().auth().oauth2(destino).get("/api/produtos/{id}", destinoProduto).then().statusCode(200)
                .body("saldoFisico", equalTo(3));
        given().auth().oauth2(origem).get("/api/transferencias/{id}/recebimentos", id).then().statusCode(200)
                .body("quantidade", equalTo(List.of(1, 2)));
    }

    private long habilitarTransferenciaEntreUnidades() {
        long origemId = Long.parseLong(System.getenv("WMS_TESTE_UNIDADE_COM_PRODUTOS"));
        long destinoId = Long.parseLong(System.getenv("WMS_TESTE_OUTRA_UNIDADE"));
        QuarkusTransaction.requiringNew().run(() -> em.createNativeQuery("""
                insert into vinculo_transferencia (origem_id,destino_id,ativo,criado_em)
                values (:origem,:destino,true,localtimestamp)
                on conflict (origem_id,destino_id) do update set ativo = true
                """).setParameter("origem", origemId).setParameter("destino", destinoId).executeUpdate());
        return destinoId;
    }

    private int criarProdutoTransferivel(String token, String sku) {
        return criarProdutoTransferivel(token, sku, 0);
    }

    private int criarProdutoTransferivel(String token, String sku, int minimo) {
        String sigla = "U" + UUID.randomUUID().toString().substring(0, 6);
        int medida = given().auth().oauth2(token).contentType(ContentType.JSON)
                .body(Map.of("sigla", sigla, "descricao", "Unidade QA"))
                .post("/api/unidades").then().statusCode(201).extract().path("id");
        return given().auth().oauth2(token).contentType(ContentType.JSON)
                .body(Map.of("codigo", sku, "nome", sku, "unidadeMedidaId", medida, "estoqueMinimo", minimo))
                .post("/api/produtos").then().statusCode(201).extract().path("id");
    }

    @Test
    void relatorioDePedidosRetornaContagensParaUsuarioAutenticado() {
        String supervisor = tokenDeTeste("WMS_TESTE_UNIDADE_COM_PRODUTOS");
        String hoje = HorarioOperacional.hoje().toString();
        given().auth().oauth2(supervisor).queryParam("inicio", hoje).queryParam("fim", hoje)
                .get("/api/pedidos/relatorio").then().statusCode(200)
                .body("qtdFisico", notNullValue()).body("qtdVirtual", notNullValue())
                .body("totalUnidadesFisico", notNullValue()).body("totalUnidadesVirtual", notNullValue());
    }

    @Test
    void resumoFinanceiroRetornaValoresPorUnidade() {
        String supervisor = tokenDeTeste("WMS_TESTE_UNIDADE_COM_PRODUTOS");
        String hoje = HorarioOperacional.hoje().toString();
        given().auth().oauth2(supervisor).queryParam("inicio", hoje).queryParam("fim", hoje)
                .get("/api/financeiro/resumo").then().statusCode(200)
                .body("entradas", notNullValue()).body("vendas", notNullValue()).body("totalMovimentado", notNullValue());
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "WMS_TESTE_MVP_DESCARTAVEL", matches = "true")
    void reposicaoDescontaTransitoEPreservaMinimoDaOrigem() {
        String origem = tokenDeTeste("WMS_TESTE_UNIDADE_COM_PRODUTOS");
        String destino = tokenDeTeste("WMS_TESTE_OUTRA_UNIDADE");
        long destinoId = habilitarTransferenciaEntreUnidades();
        String sku = "REP-" + UUID.randomUUID().toString().substring(0, 8);
        int produto = criarProdutoTransferivel(origem, sku, 5);
        criarProdutoTransferivel(destino, sku, 5);
        int contagem = given().auth().oauth2(origem).contentType(ContentType.JSON)
                .body(Map.of("produtoId", produto, "quantidade", 12, "motivo", "Reposição QA"))
                .post("/api/inventarios").then().statusCode(200).extract().path("id");
        given().auth().oauth2(origem).post("/api/inventarios/{id}/aprovar", contagem).then().statusCode(200);
        given().auth().oauth2(origem).queryParam("busca", sku).get("/api/transferencias/reposicao")
                .then().statusCode(200).body("sugestoes[0].direcao", equalTo("ENVIAR"))
                .body("sugestoes[0].quantidade", equalTo(5)).body("sugestoes[0].excedente", equalTo(7));
        given().auth().oauth2(origem).contentType(ContentType.JSON)
                .body(Map.of("destinoId", destinoId, "produtoId", produto, "quantidade", 2))
                .post("/api/transferencias").then().statusCode(200);
        given().auth().oauth2(destino).queryParam("busca", sku).get("/api/transferencias/reposicao")
                .then().statusCode(200).body("sugestoes[0].direcao", equalTo("RECEBER"))
                .body("sugestoes[0].faltante", equalTo(3)).body("sugestoes[0].excedente", equalTo(5));
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "WMS_TESTE_MVP_DESCARTAVEL", matches = "true")
    void cicloVinculaContagemAprovadaEAgendaProxima() {
        String origem = tokenDeTeste("WMS_TESTE_UNIDADE_COM_PRODUTOS");
        String destino = tokenDeTeste("WMS_TESTE_OUTRA_UNIDADE");
        String sku = "CIC-" + UUID.randomUUID().toString().substring(0, 8);
        int produto = criarProdutoTransferivel(origem, sku);
        Integer responsavel = given().auth().oauth2(origem).get("/api/auth/eu")
                .then().statusCode(200).extract().path("id");
        String base = "/api/inventarios/ciclos";
        var hoje = HorarioOperacional.hoje();
        int ciclo = given().auth().oauth2(origem).contentType(ContentType.JSON)
                .body(Map.of("produtoId", produto, "responsavelId", responsavel, "intervaloDias", 7,
                        "prazo", hoje.minusDays(1).toString()))
                .post(base).then().statusCode(201).body("atrasada", equalTo(true))
                .body("situacao", equalTo("PENDENTE")).extract().path("id");
        given().auth().oauth2(destino).get(base + "/{id}", ciclo).then().statusCode(404);
        int contagem = given().auth().oauth2(origem).contentType(ContentType.JSON)
                .body(Map.of("produtoId", produto, "cicloId", ciclo, "quantidade", 0, "motivo", "Contagem cíclica QA"))
                .post("/api/inventarios").then().statusCode(200).extract().path("id");
        given().auth().oauth2(origem).get(base + "/{id}", ciclo).then().statusCode(200)
                .body("situacao", equalTo("EM_APROVACAO")).body("contagemId", equalTo(contagem));
        for (int tentativa = 0; tentativa < 2; tentativa++) {
            given().auth().oauth2(origem).post("/api/inventarios/{id}/aprovar", contagem).then().statusCode(200);
        }
        given().auth().oauth2(origem).get(base + "/{id}", ciclo).then().statusCode(200).body("situacao", equalTo("CONCLUIDA"));
        given().auth().oauth2(origem).get(base).then().statusCode(200)
                .body("findAll { it.sku == '" + sku + "' && it.situacao == 'PENDENTE' }.prazo",
                        equalTo(List.of(hoje.plusDays(7).toString())));
        given().auth().oauth2(origem).get(base + "/acuracidade").then().statusCode(200)
                .body("[-1].exatas", greaterThan(0));
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "WMS_TESTE_MVP_DESCARTAVEL", matches = "true")
    void loteMantemRastreioDoRecebimentoAExpedicao() {
        String supervisor = tokenDeTeste("WMS_TESTE_UNIDADE_COM_PRODUTOS");
        String outraUnidade = tokenDeTeste("WMS_TESTE_OUTRA_UNIDADE");
        int medida = given().auth().oauth2(supervisor).get("/api/unidades")
                .then().statusCode(200).extract().path("[0].id");
        String sku = "LOTE-" + UUID.randomUUID().toString().substring(0, 8);
        String baseEan = "%012d".formatted(ThreadLocalRandom.current().nextLong(1_000_000_000_000L));
        int soma = java.util.stream.IntStream.range(0, 12)
                .map(i -> (baseEan.charAt(i) - '0') * (i % 2 == 0 ? 1 : 3)).sum();
        String ean = baseEan + ((10 - soma % 10) % 10);
        int produto = given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .body(Map.of("codigo", sku, "nome", "Produto com lotes", "unidadeMedidaId", medida,
                        "ean13", ean, "controlaLote", true))
                .post("/api/produtos").then().statusCode(201).body("controlaLote", equalTo(true))
                .extract().path("id");

        String validadeCurta = HorarioOperacional.hoje().plusDays(7).toString();
        String validadeLonga = HorarioOperacional.hoje().plusDays(30).toString();
        int nota = given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .body(Map.of("fornecedor", "Teste", "notaFiscal", sku, "itens", List.of(
                        Map.of("produtoId", produto, "quantidade", 1, "custoUnitario", 10,
                                "codigoLote", "LONGO", "validade", validadeLonga),
                        Map.of("produtoId", produto, "quantidade", 1, "custoUnitario", 10,
                                "codigoLote", "CURTO", "validade", validadeCurta))))
                .post("/api/recebimentos").then().statusCode(201).extract().path("id");
        String conferencia = "/api/recebimentos/" + nota + "/coletor";
        given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .body(Map.of("ean13", ean, "variacao", 1))
                .post(conferencia + "/conferir").then().statusCode(409);
        for (String lote : List.of("LONGO", "CURTO")) {
            given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                    .body(Map.of("ean13", ean, "variacao", 1, "codigoLote", lote))
                    .post(conferencia + "/conferir").then().statusCode(200)
                    .body("itens.find { it.codigoLote == '" + lote + "' }.quantidadeConferida", equalTo(1));
        }
        given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .post(conferencia + "/concluir").then().statusCode(200);

        int saldoCurto = given().auth().oauth2(supervisor).queryParam("produtoId", produto).get("/api/lotes")
                .then().statusCode(200).body("lote", equalTo(List.of("CURTO", "LONGO"))).extract().path("[0].saldoId");
        given().auth().oauth2(outraUnidade).queryParam("produtoId", produto).get("/api/lotes")
                .then().statusCode(200).body("size()", equalTo(0));
        liberarAtualizacaoDeAlertas();
        given().auth().oauth2(supervisor).queryParam("tipo", "VALIDADE_LOTE").get("/api/alertas/central")
                .then().statusCode(200).body("alertas.destinoId", hasItem(saldoCurto));
        given().auth().oauth2(supervisor).get("/api/lotes/{id}", saldoCurto).then().statusCode(200)
                .body("lote", equalTo("CURTO")).body("quantidade", equalTo(1));
        given().auth().oauth2(outraUnidade).get("/api/lotes/{id}", saldoCurto).then().statusCode(404);
        String rastreabilidade = "/api/lotes/rastreabilidade";
        int loteCurto = given().auth().oauth2(supervisor).queryParam("sku", sku).queryParam("codigo", "CURTO")
                .get(rastreabilidade).then().statusCode(200).body("size()", equalTo(1)).extract().path("[0].id");
        String detalheLote = rastreabilidade + "/" + loteCurto;
        given().auth().oauth2(outraUnidade).get(detalheLote).then().statusCode(404);
        decidirLote(supervisor, detalheLote, true);
        int pedidoAlternativo = given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .body(Map.of("tipo", "FISICO", "itens", List.of(Map.of("produtoId", produto, "quantidade", 1))))
                .post("/api/pedidos").then().statusCode(201).extract().path("id");
        given().auth().oauth2(supervisor).get("/api/expedicoes/coletor/separacao/{id}", pedidoAlternativo)
                .then().statusCode(200).body("itens[0].lotes[0].lote", equalTo("LONGO"));
        given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .post("/api/pedidos/{id}/cancelar", pedidoAlternativo).then().statusCode(200);
        decidirLote(supervisor, detalheLote, false);
        int endereco = given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .body(Map.of("codigo", sku)).post("/api/enderecos").then().statusCode(200).extract().path("id");
        given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .body(Map.of("saldoId", saldoCurto, "destinoId", endereco, "quantidade", 1, "motivo", "Armazenagem QA"))
                .post("/api/lotes/movimentar").then().statusCode(200);
        int pedido = given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .body(Map.of("tipo", "FISICO", "itens", List.of(Map.of("produtoId", produto, "quantidade", 1))))
                .post("/api/pedidos").then().statusCode(201).extract().path("id");
        int expedicao = given().auth().oauth2(supervisor).contentType(ContentType.JSON).body(Map.of("pedidoId", pedido))
                .post("/api/expedicoes").then().statusCode(201).extract().path("id");
        String separacao = "/api/expedicoes/coletor/separacao/" + pedido;
        int saldoReservado = given().auth().oauth2(supervisor).get(separacao).then().statusCode(200)
                .body("itens[0].lotes[0].lote", equalTo("CURTO")).body("itens[0].lotes[0].enderecoId", equalTo(endereco))
                .extract().path("itens[0].lotes[0].saldoId");
        given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .body(Map.of("codigo", ean, "enderecoId", endereco)).post(separacao + "/ler").then().statusCode(409);
        decidirLote(supervisor, detalheLote, true);
        given().auth().oauth2(supervisor).get(detalheLote).then().statusCode(200)
                .body("lote.reservado", equalTo(1)).body("reservas[0].pedidoId", equalTo(pedido))
                .body("posicoes.find { it.saldoId == " + saldoReservado + " }.fisico", equalTo(1))
                .body("documentos[0].id", equalTo(nota)).body("historico[0].bloqueado", equalTo(true));
        given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .body(Map.of("codigo", ean, "enderecoId", endereco, "saldoLoteId", saldoReservado))
                .post(separacao + "/ler").then().statusCode(409);
        liberarAtualizacaoDeAlertas();
        given().auth().oauth2(supervisor).queryParam("tipo", "BLOQUEIO_LOTE").get("/api/alertas/central")
                .then().statusCode(200).body("alertas.destinoId", hasItem(loteCurto));
        decidirLote(supervisor, detalheLote, false);
        given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .body(Map.of("codigo", ean, "enderecoId", endereco, "saldoLoteId", saldoReservado))
                .post(separacao + "/ler").then().statusCode(200).body("itens[0].lotes[0].separadas", equalTo(1));
        given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .post(separacao + "/concluir").then().statusCode(204);

        String checkout = "/api/expedicoes/checkout/" + pedido;
        var volume = given().auth().oauth2(supervisor).contentType(ContentType.JSON).body(Map.of())
                .post(checkout + "/volumes").then().statusCode(200).extract();
        int volumeId = volume.path("volumes[0].id");
        String etiqueta = volume.path("volumes[0].codigo");
        given().auth().oauth2(supervisor).contentType(ContentType.JSON).body(Map.of("codigo", ean, "embalagens", 1))
                .post(checkout + "/volumes/" + volumeId + "/itens").then().statusCode(200);
        decidirLote(supervisor, detalheLote, true);
        given().auth().oauth2(supervisor).get(checkout).then().statusCode(200);
        given().auth().oauth2(supervisor).post(checkout + "/concluir").then().statusCode(409);
        decidirLote(supervisor, detalheLote, false);
        given().auth().oauth2(supervisor).post(checkout + "/concluir").then().statusCode(200);
        String saida = "/api/expedicoes/coletor/expedicao/" + expedicao;
        given().auth().oauth2(supervisor).contentType(ContentType.JSON).body(Map.of("codigo", etiqueta))
                .post(saida + "/ler").then().statusCode(200);
        decidirLote(supervisor, detalheLote, true);
        given().auth().oauth2(supervisor).contentType(ContentType.JSON).body(Map.of("codigo", etiqueta))
                .post(saida + "/ler").then().statusCode(409);
        given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .post(saida + "/concluir").then().statusCode(409);
        decidirLote(supervisor, detalheLote, false);
        given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .post(saida + "/concluir").then().statusCode(204);
        var estoque = given().auth().oauth2(supervisor).queryParam("produtoId", produto).get("/api/lotes")
                .then().statusCode(200).body("lote", equalTo(List.of("LONGO"))).extract();
        given().auth().oauth2(supervisor).get("/api/lotes/historico").then().statusCode(200)
                .body("find { it.saldoId == " + saldoReservado + " && it.tipo == 'EXPEDICAO' }.quantidade", equalTo(-1));
        int saldoLongo = estoque.path("[0].saldoId");
        given().auth().oauth2(supervisor).get(detalheLote).then().statusCode(200)
                .body("lote.fisico", equalTo(0)).body("reservas.size()", equalTo(0))
                .body("documentos.find { it.tipo == 'PEDIDO' }.id", equalTo(pedido))
                .body("documentos.find { it.tipo == 'PEDIDO' }.quantidade", equalTo(1));
        int carga = given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .body(Map.of("transportadora", "Teste de rastreabilidade", "expedicoes", List.of(expedicao)))
                .post("/api/cargas").then().statusCode(200).extract().as(Integer.class);
        conferirCarregamento(supervisor, carga);
        decidirLote(supervisor, detalheLote, true);
        given().auth().oauth2(supervisor).contentType(ContentType.JSON).body(Map.of("evento", "COLETA"))
                .post("/api/cargas/{id}/eventos", carga).then().statusCode(409);
        decidirLote(supervisor, detalheLote, false);
        given().auth().oauth2(supervisor).contentType(ContentType.JSON).body(Map.of("evento", "COLETA"))
                .post("/api/cargas/{id}/eventos", carga).then().statusCode(200);
        conferirOperacoesPorLote(supervisor, outraUnidade, produto, pedido, sku, saldoReservado, saldoLongo, validadeLonga);
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "WMS_TESTE_MVP_DESCARTAVEL", matches = "true")
    void realocaReservaEReiniciaPreparoComHistorico() {
        String supervisor = tokenDeTeste("WMS_TESTE_UNIDADE_COM_PRODUTOS");
        String outraUnidade = tokenDeTeste("WMS_TESTE_OUTRA_UNIDADE");
        int medida = given().auth().oauth2(supervisor).get("/api/unidades").then().statusCode(200).extract().path("[0].id");
        String sku = "REAL-" + UUID.randomUUID().toString().substring(0, 8);
        String base = "%012d".formatted(ThreadLocalRandom.current().nextLong(1_000_000_000_000L));
        int soma = java.util.stream.IntStream.range(0, 12).map(i -> (base.charAt(i) - '0') * (i % 2 == 0 ? 1 : 3)).sum();
        String ean = base + ((10 - soma % 10) % 10);
        int produto = given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .body(Map.of("codigo", sku, "nome", "Produto QA realocação", "unidadeMedidaId", medida,
                        "ean13", ean, "controlaLote", true)).post("/api/produtos").then().statusCode(201).extract().path("id");

        var hoje = HorarioOperacional.hoje();
        var codigos = List.of("ORIGEM", "PRIMEIRO", "SEGUNDO", "TERCEIRO");
        var itens = java.util.stream.IntStream.range(0, codigos.size()).mapToObj(i -> Map.of(
                "produtoId", produto, "quantidade", i == 0 ? 2 : 1, "custoUnitario", 10,
                "codigoLote", codigos.get(i), "validade", hoje.plusDays(i + 4).toString())).toList();
        int nota = given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .body(Map.of("fornecedor", "Fornecedor QA", "notaFiscal", sku, "itens", itens))
                .post("/api/recebimentos").then().statusCode(201).extract().path("id");
        String conferencia = "/api/recebimentos/" + nota + "/coletor";
        for (var codigo : codigos) {
            for (int i = 0; i < ("ORIGEM".equals(codigo) ? 2 : 1); i++) {
                given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                        .body(Map.of("ean13", ean, "variacao", 1, "codigoLote", codigo))
                        .post(conferencia + "/conferir").then().statusCode(200);
            }
        }
        given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .post(conferencia + "/concluir").then().statusCode(200);
        var saldos = given().auth().oauth2(supervisor).queryParam("produtoId", produto).get("/api/lotes").then().statusCode(200).extract();
        int lote = saldos.path("[0].loteId");
        int saldoOrigem = saldos.path("[0].saldoId");
        int lotePrimeiro = saldos.path("[1].loteId");

        int pedido = pedidoRealocacao(supervisor, produto, 2);
        String separacao = "/api/expedicoes/coletor/separacao/" + pedido;
        lerLoteRealocacao(supervisor, separacao, ean, saldoOrigem);
        lerLoteRealocacao(supervisor, separacao, ean, saldoOrigem);
        given().auth().oauth2(supervisor).contentType(ContentType.JSON).post(separacao + "/concluir").then().statusCode(204);
        String checkout = "/api/expedicoes/checkout/" + pedido;
        String etiquetaAntiga = prepararVolumeRealocacao(supervisor, checkout, ean);

        String detalhe = "/api/lotes/rastreabilidade/" + lote;
        String realocacao = detalhe + "/reservas/" + pedido + "/realocacao";
        given().auth().oauth2(supervisor).get(realocacao).then().statusCode(409);
        decidirLote(supervisor, detalhe, true);
        given().auth().oauth2(outraUnidade).get(realocacao).then().statusCode(404);
        String login = "operador-realoc-" + UUID.randomUUID();
        String senha = given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .body(Map.of("nome", "Operador QA", "login", login, "permissoesTelas", List.of("ESTOQUE", "PEDIDOS")))
                .post("/api/usuarios").then().statusCode(201).extract().path("senhaTemporaria");
        String operador = completarTrocaSenha(login, senha, senhas.gerarTemporaria() + "!");
        given().auth().oauth2(operador).get(realocacao).then().statusCode(403);

        var previa = given().auth().oauth2(supervisor).get(realocacao).then().statusCode(200)
                .body("quantidadeOrigem", equalTo(2)).body("disponivel", equalTo(3))
                .body("temPreparo", equalTo(true)).extract();
        String versao = previa.path("versaoPreparo");
        var dados = new java.util.HashMap<String, Object>(Map.of("quantidadeOrigem", 2, "quantidadeRealocada", 2,
                "versaoPreparo", versao, "motivo", "Lote retido pelo controle de qualidade"));
        given().auth().oauth2(supervisor).contentType(ContentType.JSON).body(dados).post(realocacao).then().statusCode(409);
        dados.put("devolucaoConfirmada", true);
        dados.put("versaoPreparo", "versao-desatualizada");
        given().auth().oauth2(supervisor).contentType(ContentType.JSON).body(dados).post(realocacao).then().statusCode(409);
        dados.put("versaoPreparo", versao);
        String chave = UUID.randomUUID().toString();
        int registro = criarComChave(supervisor, realocacao, chave, dados).then().statusCode(200)
                .body("destinos.lote", equalTo(List.of("PRIMEIRO", "SEGUNDO")))
                .body("reiniciouPreparo", equalTo(true)).extract().path("id");
        criarComChave(supervisor, realocacao, chave, dados).then().statusCode(200).body("id", equalTo(registro));
        given().auth().oauth2(supervisor).get(detalhe).then().statusCode(200)
                .body("lote.fisico", equalTo(2)).body("lote.reservado", equalTo(0));
        given().auth().oauth2(supervisor).get(detalhe + "/realocacoes").then().statusCode(200)
                .body("registros.id", equalTo(List.of(registro)));
        given().auth().oauth2(supervisor).get("/api/lotes/rastreabilidade/{id}/realocacoes", lotePrimeiro)
                .then().statusCode(200).body("registros.id", equalTo(List.of(registro)));

        given().auth().oauth2(outraUnidade).get(detalhe + "/realocacoes").then().statusCode(404);
        given().auth().oauth2(supervisor).get(checkout).then().statusCode(409);
        given().auth().oauth2(supervisor).get("/api/produtos/{id}", produto).then().statusCode(200)
                .body("saldoFisico", equalTo(5)).body("saldoReservado", equalTo(2));
        var coleta = given().auth().oauth2(supervisor).get(separacao).then().statusCode(200)
                .body("itens[0].lotes.separadas", equalTo(List.of(0, 0))).extract();
        List<Integer> novosSaldos = coleta.path("itens[0].lotes.saldoId");
        for (int saldo : novosSaldos) lerLoteRealocacao(supervisor, separacao, ean, saldo);
        given().auth().oauth2(supervisor).contentType(ContentType.JSON).post(separacao + "/concluir").then().statusCode(204);
        given().auth().oauth2(supervisor).get(checkout).then().statusCode(200).body("volumes.size()", equalTo(0));
        String etiquetaNova = prepararVolumeRealocacao(supervisor, checkout, ean);
        int expedicao = given().auth().oauth2(supervisor).get(checkout).then().statusCode(200).extract().path("expedicaoId");
        String saida = "/api/expedicoes/coletor/expedicao/" + expedicao;
        given().auth().oauth2(supervisor).contentType(ContentType.JSON).body(Map.of("codigo", etiquetaAntiga))
                .post(saida + "/ler").then().statusCode(422);
        given().auth().oauth2(supervisor).contentType(ContentType.JSON).body(Map.of("codigo", etiquetaNova))
                .post(saida + "/ler").then().statusCode(200);
        given().auth().oauth2(supervisor).contentType(ContentType.JSON).post(saida + "/concluir").then().statusCode(204);
        validarReducaoDeLoteVencido(supervisor, produto, lote, detalhe, hoje);
    }

    private void validarReducaoDeLoteVencido(String token, int produto, int lote, String detalhe, java.time.LocalDate hoje) {
        decidirLote(token, detalhe, false);
        int pedido = pedidoRealocacao(token, produto, 2);
        QuarkusTransaction.requiringNew().run(() -> {
            definirUnidadeDosAlertas();
            em.createNativeQuery("update lote_estoque set validade = :validade where id = :lote")
                    .setParameter("validade", hoje.minusDays(1)).setParameter("lote", lote).executeUpdate();
        });
        String realocacao = detalhe + "/reservas/" + pedido + "/realocacao";
        String versao = given().auth().oauth2(token).get(realocacao).then().statusCode(200)
                .body("disponivel", equalTo(1)).body("minimo", equalTo(1)).body("temPreparo", equalTo(false))
                .extract().path("versaoPreparo");
        var dados = new java.util.HashMap<String, Object>(Map.of("quantidadeOrigem", 2, "quantidadeRealocada", 2,
                "versaoPreparo", versao, "motivo", "Reposição parcial autorizada"));
        given().auth().oauth2(token).contentType(ContentType.JSON).body(dados).post(realocacao).then().statusCode(409);
        given().auth().oauth2(token).get(detalhe).then().statusCode(200).body("lote.reservado", equalTo(2));
        dados.put("quantidadeRealocada", 1);
        given().auth().oauth2(token).contentType(ContentType.JSON).body(dados).post(realocacao).then().statusCode(200)
                .body("quantidadeRealocada", equalTo(1)).body("destinos[0].lote", equalTo("TERCEIRO"))
                .body("reiniciouPreparo", equalTo(false));
        given().auth().oauth2(token).get("/api/pedidos/{id}", pedido).then().statusCode(200)
                .body("itens[0].quantidade", equalTo(1)).body("itens[0].quantidadeSolicitada", equalTo(2));
        given().auth().oauth2(token).get("/api/produtos/{id}", produto).then().statusCode(200)
                .body("saldoFisico", equalTo(3)).body("saldoReservado", equalTo(1));
    }

    private int pedidoRealocacao(String token, int produto, int quantidade) {
        return given().auth().oauth2(token).contentType(ContentType.JSON)
                .body(Map.of("tipo", "FISICO", "itens", List.of(Map.of("produtoId", produto, "quantidade", quantidade))))
                .post("/api/pedidos").then().statusCode(201).extract().path("id");
    }

    private void lerLoteRealocacao(String token, String rota, String ean, int saldo) {
        given().auth().oauth2(token).contentType(ContentType.JSON).body(Map.of("codigo", ean, "saldoLoteId", saldo))
                .post(rota + "/ler").then().statusCode(200);
    }

    private String prepararVolumeRealocacao(String token, String checkout, String ean) {
        var volume = given().auth().oauth2(token).contentType(ContentType.JSON).body(Map.of())
                .post(checkout + "/volumes").then().statusCode(200).extract();
        int volumeId = volume.path("volumes[0].id");
        given().auth().oauth2(token).contentType(ContentType.JSON).body(Map.of("codigo", ean, "embalagens", 2))
                .post(checkout + "/volumes/" + volumeId + "/itens").then().statusCode(200);
        given().auth().oauth2(token).post(checkout + "/concluir").then().statusCode(200);
        return volume.path("volumes[0].codigo");
    }

    private void decidirLote(String token, String detalhe, boolean bloqueado) {
        given().auth().oauth2(token).contentType(ContentType.JSON)
                .body(Map.of("bloqueado", bloqueado, "motivo", "Teste de rastreabilidade"))
                .post(detalhe + "/decidir").then().statusCode(200);
    }

    private void conferirOperacoesPorLote(String origem, String destino, int produto, int pedido, String sku,
            int saldoExpedido, int saldoLongo, String validadeLonga) {
        String numero = given().auth().oauth2(origem).get("/api/pedidos/{id}", pedido)
                .then().statusCode(200).extract().path("numero");
        given().auth().oauth2(origem).queryParam("numero", numero).get("/api/retornos/pedidos").then().statusCode(200)
                .body("itens[0].lotes[0].saldoId", equalTo(saldoExpedido))
                .body("itens[0].lotes[0].devolvivel", equalTo(1));
        given().auth().oauth2(origem).contentType(ContentType.JSON)
                .body(Map.of("pedidoId", pedido, "produtoId", produto, "quantidade", 1, "motivo", "Lote incorreto",
                        "saldoLoteId", saldoLongo)).post("/api/retornos").then().statusCode(409);
        int devolucao = given().auth().oauth2(origem).contentType(ContentType.JSON)
                .body(Map.of("pedidoId", pedido, "produtoId", produto, "quantidade", 1, "motivo", "Devolução QA",
                        "saldoLoteId", saldoExpedido)).post("/api/retornos").then().statusCode(200).extract().as(Integer.class);
        given().auth().oauth2(origem).queryParam("produtoId", produto).get("/api/lotes")
                .then().statusCode(200).body("lote", equalTo(List.of("LONGO")));
        QuarkusTransaction.requiringNew().run(() -> {
            definirUnidadeDosAlertas();
            em.createNativeQuery("update retorno_estoque set saldo_lote_id = null where id = :id")
                    .setParameter("id", devolucao).executeUpdate();
        });
        given().auth().oauth2(origem).get("/api/retornos/{id}/lotes", devolucao).then().statusCode(200)
                .body("[0].saldoId", equalTo(saldoExpedido));
        given().auth().oauth2(origem).contentType(ContentType.JSON)
                .body(Map.of("destino", "REINTEGRADA", "saldoLoteId", saldoExpedido))
                .post("/api/retornos/{id}/decidir", devolucao).then().statusCode(204);
        given().auth().oauth2(origem).queryParam("numero", numero).get("/api/retornos/pedidos").then().statusCode(200)
                .body("itens[0].lotes.size()", equalTo(0));

        int contagem = contarLote(origem, produto, saldoLongo, 4, 1);
        given().auth().oauth2(origem).post("/api/inventarios/{id}/aprovar", contagem).then().statusCode(200);
        int obsoleta = contarLote(origem, produto, saldoLongo, 3, 4);
        int avaria = given().auth().oauth2(origem).contentType(ContentType.JSON)
                .body(Map.of("produtoId", produto, "saldoLoteId", saldoLongo, "quantidade", 1, "motivo", "Avaria QA"))
                .post("/api/retornos").then().statusCode(200).extract().as(Integer.class);
        given().auth().oauth2(origem).queryParam("produtoId", produto).get("/api/lotes").then().statusCode(200)
                .body("find { it.saldoId == " + saldoLongo + " }.quantidade", equalTo(3));
        given().auth().oauth2(origem).contentType(ContentType.JSON).body(Map.of("destino", "REINTEGRADA"))
                .post("/api/retornos/{id}/decidir", avaria).then().statusCode(204);
        given().auth().oauth2(origem).post("/api/inventarios/{id}/aprovar", obsoleta).then().statusCode(409);
        int ajuste = contarLote(origem, produto, saldoLongo, 3, 4);
        given().auth().oauth2(origem).post("/api/inventarios/{id}/aprovar", ajuste).then().statusCode(200);

        long destinoId = habilitarTransferenciaEntreUnidades();
        int medidaDestino = given().auth().oauth2(destino).get("/api/unidades")
                .then().statusCode(200).extract().path("[0].id");
        int produtoDestino = given().auth().oauth2(destino).contentType(ContentType.JSON)
                .body(Map.of("codigo", sku, "nome", "Produto com lotes", "unidadeMedidaId", medidaDestino, "controlaLote", true))
                .post("/api/produtos").then().statusCode(201).extract().path("id");
        int loteLongo = given().auth().oauth2(origem).get("/api/lotes/{id}", saldoLongo)
                .then().statusCode(200).extract().path("loteId");
        String detalheLongo = "/api/lotes/rastreabilidade/" + loteLongo;
        var envio = Map.of("destinoId", destinoId, "produtoId", produto, "saldoLoteId", saldoLongo, "quantidade", 2);
        decidirLote(origem, detalheLongo, true);
        given().auth().oauth2(origem).contentType(ContentType.JSON).body(envio)
                .post("/api/transferencias").then().statusCode(409);
        decidirLote(origem, detalheLongo, false);
        int transferencia = given().auth().oauth2(origem).contentType(ContentType.JSON).body(envio)
                .post("/api/transferencias").then().statusCode(200).extract().as(Integer.class);
        String recebimento = "/api/transferencias/" + transferencia + "/receber";
        given().auth().oauth2(destino).contentType(ContentType.JSON).body(Map.of("quantidade", 1, "codigoLote", "CURTO"))
                .post(recebimento).then().statusCode(409);
        String chave = UUID.randomUUID().toString();
        for (int tentativa = 0; tentativa < 2; tentativa++) {
            given().auth().oauth2(destino).contentType(ContentType.JSON).header("Idempotency-Key", chave)
                    .body(Map.of("quantidade", 1, "codigoLote", "LONGO")).post(recebimento).then().statusCode(200);
        }
        given().auth().oauth2(destino).queryParam("produtoId", produtoDestino).get("/api/lotes").then().statusCode(200)
                .body("[0].quantidade", equalTo(1)).body("[0].validade", equalTo(validadeLonga));
        given().auth().oauth2(destino).contentType(ContentType.JSON).body(Map.of("quantidade", 1, "codigoLote", "LONGO"))
                .post(recebimento).then().statusCode(200);
        given().auth().oauth2(destino).queryParam("produtoId", produtoDestino).get("/api/lotes").then().statusCode(200)
                .body("[0].lote", equalTo("LONGO")).body("[0].quantidade", equalTo(2));
        given().auth().oauth2(origem).queryParam("produtoId", produto).get("/api/lotes").then().statusCode(200)
                .body("find { it.saldoId == " + saldoLongo + " }.quantidade", equalTo(1));
        given().auth().oauth2(origem).get(detalheLongo).then().statusCode(200)
                .body("transferencias[0].id", equalTo(transferencia)).body("transferencias[0].recebida", equalTo(2));
        int loteDestino = given().auth().oauth2(destino).queryParam("sku", sku).queryParam("codigo", "LONGO")
                .get("/api/lotes/rastreabilidade").then().statusCode(200).extract().path("[0].id");
        decidirLote(origem, detalheLongo, true);
        given().auth().oauth2(destino).get("/api/lotes/rastreabilidade/{id}", loteDestino).then().statusCode(200)
                .body("transferencias[0].id", equalTo(transferencia)).body("lote.bloqueadoEm", nullValue());
        decidirLote(origem, detalheLongo, false);

        given().auth().oauth2(origem).contentType(ContentType.JSON)
                .body(Map.of("saldoId", saldoLongo, "quantidade", 1, "motivo", "Baixa de teste"))
                .post("/api/lotes/baixar").then().statusCode(200);
        given().auth().oauth2(origem).get("/api/produtos/{id}", produto).then().statusCode(200)
                .body("saldoFisico", equalTo(1)).body("saldoReservado", equalTo(0));
        given().auth().oauth2(origem).queryParam("produtoId", produto).get("/api/lotes").then().statusCode(200)
                .body("lote", equalTo(List.of("CURTO")));
    }

    private int contarLote(String token, int produto, int saldo, int quantidade, int anterior) {
        return given().auth().oauth2(token).contentType(ContentType.JSON)
                .body(Map.of("produtoId", produto, "saldoLoteId", saldo, "quantidade", quantidade, "motivo", "Contagem QA"))
                .post("/api/inventarios").then().statusCode(200)
                .body("codigoLote", equalTo("LONGO")).body("saldoAnterior", equalTo(anterior)).extract().path("id");
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "WMS_TESTE_MVP_DESCARTAVEL", matches = "true")
    void doisOperadoresCompartilhamConferenciaComRepeticaoEInventarioIsolado() {
        String supervisor = tokenDeTeste("WMS_TESTE_UNIDADE_COM_PRODUTOS");
        String outraUnidade = tokenDeTeste("WMS_TESTE_OUTRA_UNIDADE");
        given().get("/q/health/ready").then().statusCode(200).body("status", equalTo("UP"));
        String login = "mvp-operador-" + UUID.randomUUID();
        String temporaria = given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .body(Map.of("nome", "Operador QA", "login", login, "permissoesTelas", List.of("RECEBIMENTOS", "ESTOQUE"),
                        "funcaoSeparador", true, "funcaoConferente", true))
                .post("/api/usuarios").then().statusCode(201).extract().path("senhaTemporaria");
        String operador = completarTrocaSenha(login, temporaria, senhas.gerarTemporaria() + "!");
        given().auth().oauth2(supervisor).get("/api/usuarios").then().statusCode(200)
                .body("find { it.login == '" + login + "' }.funcaoSeparador", equalTo(true))
                .body("find { it.login == '" + login + "' }.funcaoConferente", equalTo(true));
        int medida = given().auth().oauth2(supervisor).get("/api/unidades")
                .then().statusCode(200).extract().path("[0].id");
        String codigo = "MVP-" + UUID.randomUUID().toString().substring(0, 6);
        String baseEan = "%012d".formatted(ThreadLocalRandom.current().nextLong(1_000_000_000_000L));
        int soma = java.util.stream.IntStream.range(0, 12)
                .map(i -> (baseEan.charAt(i) - '0') * (i % 2 == 0 ? 1 : 3)).sum();
        String ean = baseEan + ((10 - soma % 10) % 10);
        int produto = given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .body(Map.of("codigo", codigo, "nome", "Produto QA", "unidadeMedidaId", medida, "ean13", ean))
                .post("/api/produtos").then().statusCode(201).extract().path("id");
        int nota = given().auth().oauth2(operador).contentType(ContentType.JSON)
                .body(Map.of("fornecedor", "Teste", "notaFiscal", codigo,
                        "itens", List.of(Map.of("produtoId", produto, "quantidade", 2, "custoUnitario", 10))))
                .post("/api/recebimentos").then().statusCode(201).extract().path("id");
        String chave = UUID.randomUUID().toString();
        String rotaLeitura = "/api/recebimentos/" + nota + "/coletor/conferir";
        var leitura = Map.of("ean13", ean, "variacao", 1);
        java.util.concurrent.CompletableFuture.allOf(
                java.util.concurrent.CompletableFuture.runAsync(() -> given().auth().oauth2(operador)
                        .contentType(ContentType.JSON).header("Idempotency-Key", chave).body(leitura)
                        .post(rotaLeitura).then().statusCode(200).body("itens[0].quantidadeConferida", equalTo(1))),
                java.util.concurrent.CompletableFuture.runAsync(() -> given().auth().oauth2(supervisor)
                        .contentType(ContentType.JSON).header("Idempotency-Key", chave).body(leitura)
                        .post(rotaLeitura).then().statusCode(200).body("itens[0].quantidadeConferida", equalTo(1))))
                .orTimeout(15, java.util.concurrent.TimeUnit.SECONDS).join();
        given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .header("Idempotency-Key", UUID.randomUUID().toString()).body(leitura)
                .post(rotaLeitura).then().statusCode(200).body("itens[0].quantidadeConferida", equalTo(2));
        given().auth().oauth2(operador).contentType(ContentType.JSON)
                .post("/api/recebimentos/{id}/coletor/concluir", nota).then().statusCode(200);
        String hoje = HorarioOperacional.hoje().toString();
        given().auth().oauth2(supervisor).queryParam("inicio", hoje).queryParam("fim", hoje)
                .get("/api/dashboard/operacional").then().statusCode(200)
                .body("findAll { it.etapa == 'RECEBIMENTO' && it.usuario == 'Operador QA' }.unidades", hasItem(2))
                .body("findAll { it.etapa == 'RECEBIMENTO' && it.usuario == 'Operador QA' }.temposMedidos", hasItem(1));
        given().auth().oauth2(operador).get("/api/dashboard/estoque").then().statusCode(403);
        int contagem = given().auth().oauth2(operador).contentType(ContentType.JSON)
                .body(Map.of("produtoId", produto, "quantidade", 3, "motivo", "Contagem de homologação"))
                .post("/api/inventarios").then().statusCode(200).body("saldoAnterior", equalTo(2)).extract().path("id");
        given().auth().oauth2(operador).post("/api/inventarios/{id}/aprovar", contagem).then().statusCode(403);
        given().auth().oauth2(outraUnidade).post("/api/inventarios/{id}/aprovar", contagem).then().statusCode(404);
        given().auth().oauth2(supervisor).post("/api/inventarios/{id}/aprovar", contagem).then().statusCode(200);
        given().auth().oauth2(supervisor).get("/api/produtos/{id}", produto).then().statusCode(200)
                .body("saldoFisico", equalTo(3));
        given().auth().oauth2(supervisor).queryParam("documento", codigo)
                .get("/api/movimentacoes").then().statusCode(200)
                .body("tipo", hasItem("ENTRADA"))
                .body("origemNumero", hasItem(codigo.toUpperCase(java.util.Locale.ROOT)));

        given().auth().oauth2(supervisor).get("/api/dashboard/estoque").then().statusCode(200)
                .body("inventariados", greaterThan(0)).body("valor > 0", equalTo(true));
        conferirSaidaPorVolumes(supervisor, operador, outraUnidade, produto, ean);
    }

    private void conferirSaidaPorVolumes(String supervisor, String operador, String outraUnidade, int produto, String ean) {
        int endereco = given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .body(Map.of("codigo", "A-" + UUID.randomUUID().toString().substring(0, 8)))
                .post("/api/enderecos").then().statusCode(200).extract().path("id");
        given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .body(Map.of("produtoId", produto, "destinoId", endereco, "quantidade", 3, "motivo", "Armazenagem de teste"))
                .post("/api/enderecos/movimentar").then().statusCode(204);
        for (int contada : List.of(2, 3)) {
            int contagem = given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                    .body(Map.of("produtoId", produto, "enderecoId", endereco, "quantidade", contada, "motivo", "Contagem por posição"))
                    .post("/api/inventarios").then().statusCode(200).body("enderecoId", equalTo(endereco)).extract().path("id");
            given().auth().oauth2(supervisor).post("/api/inventarios/{id}/aprovar", contagem).then().statusCode(200);
            given().auth().oauth2(supervisor).get("/api/enderecos/produtos/{id}", produto).then().statusCode(200)
                    .body("find { it.enderecoId == " + endereco + " }.quantidade", equalTo(contada));
        }
        int pedido = given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .body(Map.of("tipo", "FISICO", "itens", List.of(Map.of("produtoId", produto, "quantidade", 3))))
                .post("/api/pedidos").then().statusCode(201).extract().path("id");
        String separacao = "/api/expedicoes/coletor/separacao/" + pedido;
        String tarefa = "find { it.pedidoId == " + pedido + " }";
        int responsavel = given().auth().oauth2(supervisor).get("/api/auth/eu").then().statusCode(200).extract().path("id");
        given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .body(Map.of("usuarioId", responsavel, "prioridade", 2))
                .put("/api/fila-operacional/{pedido}/SEPARACAO", pedido).then().statusCode(204);
        given().auth().oauth2(supervisor).queryParam("minhas", true).get("/api/fila-operacional")
                .then().statusCode(200).body(tarefa + ".prioridade", equalTo(2))
                .body(tarefa + ".etapa", equalTo("SEPARACAO"))
                .body(tarefa + ".documentoId", equalTo(pedido));
        given().auth().oauth2(supervisor).get(separacao).then().statusCode(200)
                .body("itens[0].enderecos[0].quantidade", equalTo(3));
        given().auth().oauth2(supervisor).contentType(ContentType.JSON).body(Map.of("codigo", ean))
                .post(separacao + "/ler").then().statusCode(409);
        for (int i = 0; i < 3; i++) {
            given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                    .body(Map.of("codigo", ean, "enderecoId", endereco))
                    .post(separacao + "/ler").then().statusCode(200);
        }
        given().auth().oauth2(supervisor).get("/api/dashboard/pedidos").then().statusCode(200)
                .body("separacao", greaterThan(0)).body("reservados", greaterThan(0));
        given().auth().oauth2(supervisor).get("/api/dashboard/pedidos/SEPARACAO").then().statusCode(200)
                .body("pedidos.find { it.id == " + pedido + " }.processadas", equalTo(3))
                .body("pedidos.find { it.id == " + pedido + " }.criadoEm", notNullValue());
        given().auth().oauth2(outraUnidade).get("/api/dashboard/pedidos/ABERTOS").then().statusCode(200)
                .body("pedidos.id", not(hasItem(pedido)));
        given().auth().oauth2(supervisor).contentType(ContentType.JSON).post(separacao + "/concluir").then().statusCode(204);
        given().auth().oauth2(supervisor).get("/api/fila-operacional").then().statusCode(200)
                .body(tarefa + ".etapa", equalTo("CONFERENCIA"))
                .body(tarefa + ".documentoId", equalTo(pedido));
        given().auth().oauth2(supervisor).get("/api/expedicoes").then().statusCode(200)
                .body("pedidoId", not(hasItem(pedido)));
        given().auth().oauth2(supervisor).get("/api/dashboard/pedidos/CONFERENCIA").then().statusCode(200)
                .body("pedidos.find { it.id == " + pedido + " }.processadas", equalTo(0));
        String checkout = "/api/expedicoes/checkout/" + pedido;
        given().auth().oauth2(outraUnidade).get(checkout).then().statusCode(404);
        given().auth().oauth2(operador).get(checkout).then().statusCode(403);

        String primeiraChave = UUID.randomUUID().toString();
        var abertura = given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .header("Idempotency-Key", primeiraChave).body(Map.of())
                .post(checkout + "/volumes").then().statusCode(200).extract();
        int primeiro = abertura.path("volumes[0].id");
        String etiqueta = abertura.path("volumes[0].codigo");
        given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .header("Idempotency-Key", primeiraChave).body(Map.of())
                .post(checkout + "/volumes").then().statusCode(200).body("volumes.size()", equalTo(1));
        given().auth().oauth2(supervisor).post(checkout + "/concluir").then().statusCode(409);
        given().auth().oauth2(supervisor).contentType(ContentType.JSON).body(Map.of("codigo", ean, "embalagens", 3))
                .post(checkout + "/volumes/" + primeiro + "/itens").then().statusCode(200)
                .body("produtos[0].embalado", equalTo(3));
        for (String grupo : List.of("ABERTOS", "RESERVADOS", "CONFERENCIA")) {
            given().auth().oauth2(supervisor).get("/api/dashboard/pedidos/{grupo}", grupo).then().statusCode(200)
                    .body("pedidos.id", hasItem(pedido));
        }
        var antesDaConferencia = given().auth().oauth2(supervisor).get("/api/dashboard/pedidos")
                .then().statusCode(200).extract();
        int abertosAntes = antesDaConferencia.path("abertos");
        int reservadosAntes = antesDaConferencia.path("reservados");
        int emConferenciaAntes = antesDaConferencia.path("conferencia");
        int conferidosAntesDaConclusao = antesDaConferencia.path("conferidos");
        int prazoDias = antesDaConferencia.path("prazoDias");
        QuarkusTransaction.requiringNew().run(() -> {
            definirUnidadeDosAlertas();
            em.createQuery("update Pedido set data = :data where id = :pedido")
                    .setParameter("data", HorarioOperacional.hoje().minusDays(prazoDias + 1L))
                    .setParameter("pedido", (long) pedido).executeUpdate();
        });

        int expedicao = given().auth().oauth2(supervisor).post(checkout + "/concluir").then().statusCode(200)
                .body("expedicaoId", notNullValue()).extract().path("expedicaoId");
        validarTransicaoDoCheckout(supervisor, tarefa, pedido, expedicao, produto, endereco);
        liberarAtualizacaoDeAlertas();
        int alertaAtraso = idAlerta(supervisor, "PEDIDO_ATRASADO", pedido);

        for (String grupo : List.of("ABERTOS", "RESERVADOS", "SEPARACAO", "CONFERENCIA")) {
            given().auth().oauth2(supervisor).get("/api/dashboard/pedidos/{grupo}", grupo).then().statusCode(200)
                    .body("pedidos.id", not(hasItem(pedido)));
        }
        given().auth().oauth2(supervisor).get("/api/dashboard/pedidos/CONFERIDOS").then().statusCode(200)
                .body("pedidos.find { it.id == " + pedido + " }.processadas", equalTo(3))
                .body("pedidos.find { it.id == " + pedido + " }.status", equalTo("RESERVADO"))
                .body("pedidos.find { it.id == " + pedido + " }.statusOperacional", equalTo("CONFERIDO"));
        given().auth().oauth2(supervisor).get("/api/dashboard/pedidos/ATRASADOS").then().statusCode(200)
                .body("pedidos.find { it.id == " + pedido + " }.statusOperacional", equalTo("CONFERIDO"));
        given().auth().oauth2(supervisor).get("/api/dashboard/pedidos/EXPEDIDOS").then().statusCode(200)
                .body("pedidos.id", not(hasItem(pedido)));
        var trackingAntes = given().auth().oauth2(supervisor).get("/api/dashboard/pedidos")
                .then().statusCode(200)
                .body("abertos", equalTo(abertosAntes - 1))
                .body("reservados", equalTo(reservadosAntes - 1))
                .body("conferencia", equalTo(emConferenciaAntes - 1))
                .body("conferidos", equalTo(conferidosAntesDaConclusao + 1))
                .extract();
        int conferidosAntes = trackingAntes.path("conferidos");
        int expedidosAntes = trackingAntes.path("expedidos");
        String saida = "/api/expedicoes/coletor/expedicao/" + expedicao;
        given().auth().oauth2(supervisor).contentType(ContentType.JSON).post(saida + "/concluir").then().statusCode(409);
        given().auth().oauth2(supervisor).contentType(ContentType.JSON).body(Map.of("codigo", ean))
                .post(saida + "/ler").then().statusCode(422);
        given().auth().oauth2(supervisor).contentType(ContentType.JSON).body(Map.of("codigo", etiqueta))
                .post(saida + "/ler").then().statusCode(200).body("checkout.volumes[0].codigo", equalTo(etiqueta));
        String hoje = HorarioOperacional.hoje().toString();
        String totalVolumes = "findAll { it.etapa == 'EXPEDICAO' }.volumes.sum() ?: 0";
        int volumesAntes = given().auth().oauth2(supervisor).queryParam("inicio", hoje).queryParam("fim", hoje)
                .get("/api/dashboard/operacional").then().statusCode(200).extract().path(totalVolumes);
        given().auth().oauth2(supervisor).contentType(ContentType.JSON).post(saida + "/concluir").then().statusCode(204);
        given().auth().oauth2(supervisor).get("/api/dashboard/pedidos/CONFERIDOS").then().statusCode(200)
                .body("pedidos.id", not(hasItem(pedido)));
        given().auth().oauth2(supervisor).get("/api/dashboard/pedidos/EXPEDIDOS").then().statusCode(200)
                .body("pedidos.find { it.id == " + pedido + " }.status", equalTo("EXPEDIDO"));
        given().auth().oauth2(supervisor).get("/api/dashboard/pedidos").then().statusCode(200)
                .body("conferidos", equalTo(conferidosAntes - 1)).body("expedidos", equalTo(expedidosAntes + 1));
        given().auth().oauth2(supervisor).get("/api/fila-operacional").then().statusCode(200)
                .body("pedidoId", not(hasItem(pedido)));
        given().auth().oauth2(supervisor).get("/api/dashboard/pedidos/ATRASADOS").then().statusCode(200)
                .body("pedidos.id", not(hasItem(pedido)));
        liberarAtualizacaoDeAlertas();
        given().auth().oauth2(supervisor).queryParam("estado", "RESOLVIDOS").queryParam("tipo", "PEDIDO_ATRASADO")
                .get("/api/alertas/central").then().statusCode(200).body("alertas.id", hasItem(alertaAtraso));
        given().auth().oauth2(supervisor).get("/api/enderecos/produtos/{id}", produto).then().statusCode(200)
                .body("find { it.enderecoId == " + endereco + " }.quantidade", equalTo(0))
                .body("find { it.enderecoId == " + endereco + " }.reservado", equalTo(0));
        given().auth().oauth2(supervisor).get("/api/produtos/{id}", produto).then().statusCode(200).body("saldoFisico", equalTo(0));
        given().auth().oauth2(supervisor).queryParam("inicio", hoje).queryParam("fim", hoje)
                .get("/api/dashboard/operacional").then().statusCode(200)
                .body("etapa", hasItem("SEPARACAO"))
                .body("etapa", hasItem("CONFERENCIA"))
                .body(totalVolumes, equalTo(volumesAntes + 1));
        validarPosExpedicao(supervisor, outraUnidade, pedido, expedicao, produto);
    }

    private void validarTransicaoDoCheckout(String supervisor, String tarefa, int pedido, int expedicao, int produto, int endereco) {
        String conferido = "pedidos.find { it.id == " + pedido + " }";
        given().auth().oauth2(supervisor).contentType(ContentType.JSON).body(Map.of("prioridade", 1))
                .put("/api/fila-operacional/{pedido}/CONFERENCIA", pedido).then().statusCode(409);
        given().auth().oauth2(supervisor).get("/api/fila-operacional").then().statusCode(200)
                .body(tarefa + ".etapa", equalTo("EXPEDICAO"))
                .body(tarefa + ".documentoId", equalTo(expedicao));
        given().auth().oauth2(supervisor).get("/api/dashboard/pedidos/CONFERIDOS").then().statusCode(200)
                .body(conferido + ".expedicaoId", equalTo(expedicao));

        given().auth().oauth2(supervisor).post("/api/expedicoes/checkout/{pedido}/reabrir", pedido)
                .then().statusCode(200);
        given().auth().oauth2(supervisor).get("/api/fila-operacional").then().statusCode(200)
                .body(tarefa + ".etapa", equalTo("CONFERENCIA"))
                .body(tarefa + ".documentoId", equalTo(pedido));
        given().auth().oauth2(supervisor).get("/api/dashboard/pedidos/CONFERENCIA").then().statusCode(200)
                .body(conferido + ".expedicaoId", nullValue())
                .body(conferido + ".processadas", equalTo(3));
        given().auth().oauth2(supervisor).post("/api/expedicoes/checkout/{pedido}/concluir", pedido)
                .then().statusCode(200).body("expedicaoId", equalTo(expedicao));

        given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .post("/api/expedicoes/{id}/cancelar", expedicao).then().statusCode(200);
        given().auth().oauth2(supervisor).get("/api/fila-operacional").then().statusCode(200)
                .body("pedidoId", not(hasItem(pedido)));
        given().auth().oauth2(supervisor).get("/api/dashboard/pedidos/CONFERIDOS").then().statusCode(200)
                .body(conferido + ".statusOperacional", equalTo("CONFERIDO"))
                .body(conferido + ".expedicaoId", nullValue());
        given().auth().oauth2(supervisor).post("/api/expedicoes/{id}/retomar", expedicao).then().statusCode(200);
        given().auth().oauth2(supervisor).get("/api/fila-operacional").then().statusCode(200)
                .body(tarefa + ".etapa", equalTo("EXPEDICAO"))
                .body(tarefa + ".documentoId", equalTo(expedicao));
        given().auth().oauth2(supervisor).get("/api/produtos/{id}", produto).then().statusCode(200)
                .body("saldoFisico", equalTo(3)).body("saldoReservado", equalTo(3));
        given().auth().oauth2(supervisor).get("/api/enderecos/produtos/{id}", produto).then().statusCode(200)
                .body("find { it.enderecoId == " + endereco + " }.reservado", equalTo(3));
    }

    private void validarPosExpedicao(String supervisor, String outraUnidade, int pedido, int expedicao, int produto) {
        int carga = given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .body(Map.of("transportadora", "Transportadora QA", "rastreio", "QA-01", "expedicoes", List.of(expedicao)))
                .post("/api/cargas").then().statusCode(200).extract().as(Integer.class);
        given().auth().oauth2(outraUnidade).get("/api/cargas/{id}", carga).then().statusCode(404);
        given().auth().oauth2(supervisor).get("/api/cargas/pedidos/{id}", pedido).then().statusCode(200)
                .body("cargaId", equalTo(carga));
        given().auth().oauth2(supervisor).contentType(ContentType.JSON).body(Map.of("evento", "COLETA"))
                .post("/api/cargas/{id}/eventos", carga).then().statusCode(409);
        conferirCarregamento(supervisor, carga);
        for (String evento : List.of("COLETA", "OCORRENCIA", "ENTREGA")) {
            given().auth().oauth2(supervisor).contentType(ContentType.JSON).body(Map.of("evento", evento, "observacao", "Registro QA"))
                    .post("/api/cargas/{id}/eventos", carga).then().statusCode(200);
        }
        given().auth().oauth2(supervisor).get("/api/cargas/{id}", carga).then().statusCode(200)
                .body("carga.estado", equalTo("ENTREGUE")).body("carga.volumes", equalTo(1)).body("eventos.size()", equalTo(3));
        given().auth().oauth2(supervisor).get("/api/pedidos/{id}/rastreio", pedido).then().statusCode(200)
                .body("estado", equalTo("ENTREGUE")).body("eventos.size()", equalTo(3));

        int retorno = given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .body(Map.of("pedidoId", pedido, "produtoId", produto, "quantidade", 1, "motivo", "Devolução QA"))
                .post("/api/retornos").then().statusCode(200).extract().as(Integer.class);
        given().auth().oauth2(supervisor).get("/api/produtos/{id}", produto).then().statusCode(200)
                .body("saldoFisico", equalTo(0));
        for (int tentativa = 0; tentativa < 2; tentativa++) {
            given().auth().oauth2(supervisor).contentType(ContentType.JSON).body(Map.of("destino", "REINTEGRADA"))
                    .post("/api/retornos/{id}/decidir", retorno).then().statusCode(204);
        }
        given().auth().oauth2(supervisor).get("/api/produtos/{id}", produto).then().statusCode(200)
                .body("saldoFisico", equalTo(1));
        given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .body(Map.of("pedidoId", pedido, "produtoId", produto, "quantidade", 3, "motivo", "Quantidade excessiva"))
                .post("/api/retornos").then().statusCode(409);
    }

    private void conferirCarregamento(String token, int carga) {
        String base = "/api/cargas/" + carga + "/carregamento";
        List<String> volumes = given().auth().oauth2(token).get(base).then().statusCode(200)
                .extract().jsonPath().getList("volumes.codigo");
        for (String codigo : volumes) {
            given().auth().oauth2(token).contentType(ContentType.JSON).body(Map.of("codigo", codigo))
                    .post(base + "/ler").then().statusCode(200);
        }
        given().auth().oauth2(token).post(base + "/concluir").then().statusCode(200)
                .body("concluidoEm", notNullValue());
    }

    private String criarOperadorLocal(String token, String login, boolean delegar) {
        return given().auth().oauth2(token).contentType(ContentType.JSON)
                .body(Map.of("nome", "Pessoa de teste", "login", login, "gerenciaUsuarios", delegar))
                .post("/api/usuarios").then().statusCode(201).extract().path("senhaTemporaria");
    }

    @Test
    void controlaCadaTelaNaApiERevogaSessaoQuandoAsPermissoesMudam() {
        String titular = "teste-telas-" + UUID.randomUUID();
        String senhaTitular = senhas.gerarTemporaria();
        String operador = "teste-recepcao-" + UUID.randomUUID();
        String delegado = "teste-restrito-" + UUID.randomUUID();
        String senhaOperador = senhas.gerarTemporaria() + "!";
        Long unidade = criarSupervisorDeTeste(titular, senhaTitular);
        try {
            String tokenTitular = autenticar(titular, senhaTitular, 200, false);
            String temporaria = given().auth().oauth2(tokenTitular).contentType(ContentType.JSON)
                    .body(Map.of("nome", "Recepção", "login", operador, "permissoesTelas", List.of("RECEBIMENTOS")))
                    .post("/api/usuarios").then().statusCode(201).extract().path("senhaTemporaria");
            String tokenRecepcao = completarTrocaSenha(operador, temporaria, senhaOperador);
            given().auth().oauth2(tokenRecepcao).get("/api/auth/eu").then().statusCode(200)
                    .body("permissoesTelas", equalTo(List.of("RECEBIMENTOS")));
            given().auth().oauth2(tokenRecepcao).get("/api/recebimentos").then().statusCode(200);
            given().auth().oauth2(tokenRecepcao).get("/api/catalogo/produtos-recebimento").then().statusCode(200);
            given().auth().oauth2(tokenRecepcao).get("/api/produtos").then().statusCode(403);
            given().auth().oauth2(tokenRecepcao).get("/api/catalogo/produtos-pedido").then().statusCode(403);
            given().auth().oauth2(tokenRecepcao).get("/api/financeiro/resumo").then().statusCode(403);
            given().auth().oauth2(tokenRecepcao).contentType(ContentType.JSON).body(Map.of())
                    .post("/api/produtos").then().statusCode(403);

            int operadorId = given().auth().oauth2(tokenTitular).get("/api/usuarios").then().statusCode(200)
                    .extract().path("find { it.login == '" + operador + "' }.id");
            String tokenDelegado = completarTrocaSenha(delegado, criarOperadorLocal(tokenTitular, delegado, true), senhas.gerarTemporaria() + "!");
            given().auth().oauth2(tokenDelegado).post("/api/usuarios/{id}/redefinir-senha", operadorId).then().statusCode(403);
            given().auth().oauth2(tokenDelegado).contentType(ContentType.JSON)
                    .body(Map.of("nome", "Operador de teste", "login", "teste-novo-" + UUID.randomUUID(), "permissoesTelas", List.of("PRODUTOS")))
                    .post("/api/usuarios").then().statusCode(403);

            given().auth().oauth2(tokenTitular).contentType(ContentType.JSON)
                    .body(Map.of("nome", "Reservas", "login", operador, "permissoesTelas", List.of("RESERVAS")))
                    .put("/api/usuarios/{id}", operadorId).then().statusCode(200)
                    .body("permissoesTelas", equalTo(List.of("RESERVAS")));
            given().auth().oauth2(tokenRecepcao).get("/api/recebimentos").then().statusCode(401);
            String tokenReservas = autenticar(operador, senhaOperador, 200, false);
            given().auth().oauth2(tokenReservas).get("/api/pedidos/reservas").then().statusCode(200);
            given().auth().oauth2(tokenReservas).queryParam("status", "RESERVADO").get("/api/pedidos").then().statusCode(403);
            given().auth().oauth2(tokenReservas).contentType(ContentType.JSON)
                    .post("/api/pedidos/0/cancelar").then().statusCode(403);
            given().auth().oauth2(tokenReservas).post("/api/pedidos/reservas/0/cancelar").then().statusCode(404);
            given().auth().oauth2(tokenReservas).get("/api/recebimentos").then().statusCode(403);
        } finally {
            armazemService.excluir(unidade);
            limparAuditoria(unidade);
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "WMS_TESTE_MVP_DESCARTAVEL", matches = "true")
    void titularAjustaProprioAcessoSemDelegarOuPerderGestao() {
        String login = "teste-proprio-" + UUID.randomUUID();
        String senha = senhas.gerarTemporaria();
        Long unidade = criarSupervisorDeTeste(login, senha);
        var rota = "/api/usuarios/meu-acesso";
        try {
            String titular = autenticar(login, senha, 200, false);
            var todasTelas = java.util.Arrays.stream(mini.system.wms.entity.enums.PermissaoTela.values())
                    .map(Enum::name).toList();
            var permissoes = Map.of("permissoesTelas", List.of("ESTOQUE", "ESTRATEGIAS_EDITAR"),
                    "funcaoSeparador", true, "funcaoConferente", false);
            String delegado = "teste-delegado-" + UUID.randomUUID();
            String acessoDelegado = completarTrocaSenha(delegado, criarOperadorLocal(titular, delegado, true),
                    senhas.gerarTemporaria() + "!");
            given().contentType(ContentType.JSON).body(permissoes).put(rota).then().statusCode(401);
            given().auth().oauth2(acessoDelegado).contentType(ContentType.JSON).body(permissoes)
                    .put(rota).then().statusCode(403);
            given().auth().oauth2(titular).contentType(ContentType.JSON).body(permissoes)
                    .put(rota).then().statusCode(200).body("reautenticar", equalTo(true));
            given().auth().oauth2(titular).get("/api/auth/eu").then().statusCode(401);

            String titularRestrito = autenticar(login, senha, 200, false);
            given().auth().oauth2(titularRestrito).get("/api/auth/eu").then().statusCode(200)
                    .body("permissoesTelas", equalTo(List.of("ESTOQUE", "ESTRATEGIAS", "ESTRATEGIAS_EDITAR")));
            given().auth().oauth2(titularRestrito).get("/api/estoque").then().statusCode(200);
            given().auth().oauth2(titularRestrito).get("/api/estrategias/historico").then().statusCode(200);
            given().auth().oauth2(titularRestrito).get("/api/produtos").then().statusCode(403);
            given().auth().oauth2(titularRestrito).get("/api/integracoes/credenciais").then().statusCode(403);
            int titularId = given().auth().oauth2(titularRestrito).get("/api/usuarios").then().statusCode(200)
                    .body("find { it.perfil == 'SUPERVISOR' }.funcaoSeparador", equalTo(true))
                    .extract().path("find { it.perfil == 'SUPERVISOR' }.id");
            given().auth().oauth2(titularRestrito).post("/api/usuarios/{id}/redefinir-senha", titularId)
                    .then().statusCode(404);
            given().auth().oauth2(titularRestrito).get("/api/admin/armazens").then().statusCode(403);

            given().auth().oauth2(titularRestrito).contentType(ContentType.JSON)
                    .body(Map.of("permissoesTelas", permissoes.get("permissoesTelas"),
                            "funcaoSeparador", true, "funcaoConferente", true))
                    .put(rota).then().statusCode(200).body("reautenticar", equalTo(false));
            given().auth().oauth2(titularRestrito).get("/api/usuarios").then().statusCode(200)
                    .body("find { it.perfil == 'SUPERVISOR' }.funcaoConferente", equalTo(true));

            given().auth().oauth2(titularRestrito).contentType(ContentType.JSON)
                    .body(Map.of("permissoesTelas", List.of(), "funcaoSeparador", true, "funcaoConferente", true))
                    .put(rota).then().statusCode(200).body("reautenticar", equalTo(true));
            String titularSemTelas = autenticar(login, senha, 200, false);
            given().auth().oauth2(titularSemTelas).get("/api/auth/eu").then().statusCode(200)
                    .body("permissoesTelas", equalTo(List.of()));
            given().auth().oauth2(titularSemTelas).contentType(ContentType.JSON)
                    .body(Map.of("permissoesTelas", todasTelas, "funcaoSeparador", true, "funcaoConferente", true))
                    .put(rota).then().statusCode(200).body("reautenticar", equalTo(true));
            given().auth().oauth2(autenticar(login, senha, 200, false)).get("/api/integracoes/credenciais")
                    .then().statusCode(200);
        } finally {
            armazemService.excluir(unidade);
            limparAuditoria(unidade);
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "WMS_TESTE_MVP_DESCARTAVEL", matches = "true")
    void disputaDeReservasMantemSaldosConsistentes() throws Exception {
        String supervisor = tokenDeTeste("WMS_TESTE_UNIDADE_COM_PRODUTOS");
        int medida = given().auth().oauth2(supervisor).get("/api/unidades").then().statusCode(200).extract().path("[0].id");
        int produto = given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .body(Map.of("codigo", "QA-PARALELO-" + UUID.randomUUID().toString().substring(0, 8),
                        "nome", "Produto sintético QA", "unidadeMedidaId", medida))
                .post("/api/produtos").then().statusCode(201).extract().path("id");
        int contagem = given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .body(Map.of("produtoId", produto, "quantidade", 24, "motivo", "Saldo sintético de teste"))
                .post("/api/inventarios").then().statusCode(200).extract().path("id");
        given().auth().oauth2(supervisor).post("/api/inventarios/{id}/aprovar", contagem).then().statusCode(200);

        var corpo = Map.of("tipo", "FISICO", "canalOperacional", "ENTREGA",
                "itens", List.of(Map.of("produtoId", produto, "quantidade", 1)));
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(8)) {
            var tarefas = new java.util.ArrayList<java.util.concurrent.Callable<io.restassured.response.Response>>();
            for (int i = 0; i < 48; i++) {
                tarefas.add(() -> given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                        .body(corpo).post("/api/pedidos"));
            }
            var ids = new java.util.HashSet<Integer>();
            int recusadas = 0;
            for (var futuro : pool.invokeAll(tarefas, 45, java.util.concurrent.TimeUnit.SECONDS)) {
                var resposta = futuro.get();
                if (resposta.statusCode() == 201) {
                    resposta.then().body("status", equalTo("RESERVADO"));
                    org.junit.jupiter.api.Assertions.assertTrue(ids.add(resposta.path("id")));
                } else {
                    resposta.then().statusCode(422)
                            .body("message", org.hamcrest.Matchers.containsString("insuficiente"));
                    recusadas++;
                }
            }
            org.junit.jupiter.api.Assertions.assertEquals(24, ids.size());
            org.junit.jupiter.api.Assertions.assertEquals(24, recusadas);
            given().auth().oauth2(supervisor).get("/api/produtos/{id}", produto).then().statusCode(200)
                    .body("saldoFisico", equalTo(24)).body("saldoReservado", equalTo(24)).body("saldoDisponivel", equalTo(0));

            var cancelamentos = ids.stream().<java.util.concurrent.Callable<Integer>>map(id -> () ->
                    given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                            .post("/api/pedidos/{id}/cancelar", id).statusCode()).toList();
            for (var cancelamento : pool.invokeAll(cancelamentos, 45, java.util.concurrent.TimeUnit.SECONDS)) {
                org.junit.jupiter.api.Assertions.assertEquals(200, cancelamento.get());
            }
        }
        given().auth().oauth2(supervisor).get("/api/produtos/{id}", produto).then().statusCode(200)
                .body("saldoFisico", equalTo(24)).body("saldoReservado", equalTo(0)).body("saldoDisponivel", equalTo(24));
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "WMS_TESTE_MVP_DESCARTAVEL", matches = "true")
    void consultasOperacionaisRespondemEmArmazemELojaComAutenticacao() {
        String armazem = tokenDeTeste("WMS_TESTE_UNIDADE_COM_PRODUTOS");
        String loja = tokenDeTeste("WMS_TESTE_OUTRA_UNIDADE");
        var consultas = List.of("/dashboard/periodo", "/dashboard/pedidos", "/dashboard/estoque",
                "/dashboard/operacional", "/financeiro/resumo", "/pedidos/relatorio", "/pedidos",
                "/pedidos/reservas", "/produtos", "/estoque", "/lotes", "/lotes/rastreabilidade", "/lotes/historico",
                "/movimentacoes", "/recebimentos", "/recebimentos/previsoes", "/expedicoes", "/expedicoes/coletor/status",
                "/fila-operacional", "/cargas", "/cargas/expedicoes", "/transferencias", "/transferencias/reposicao",
                "/inventarios", "/inventarios/ciclos", "/inventarios/ciclos/acuracidade", "/alertas/central",
                "/catalogo/clientes", "/catalogo/fornecedores", "/catalogo/transportadoras", "/integracoes/credenciais",
                "/integracoes/logs", "/usuarios");
        var comPeriodo = java.util.Set.of("/dashboard/operacional", "/financeiro/resumo", "/pedidos/relatorio");
        for (var rota : consultas) {
            String caminho = "/api" + rota;
            if (comPeriodo.contains(rota)) {
                var fim = HorarioOperacional.hoje();
                caminho += "?inicio=" + fim.minusDays(30) + "&fim=" + fim;
            }
            given().auth().oauth2(armazem).get(caminho).then().statusCode(200);
            given().auth().oauth2(loja).get(caminho).then().statusCode(200);
            given().get(caminho).then().statusCode(401);
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "WMS_TESTE_MVP_DESCARTAVEL", matches = "true")
    void exclusaoComDependenciasDevolveConflitoEPreservaUsuarios() {
        String login = "teste-dependencia-" + UUID.randomUUID();
        String senha = senhas.gerarTemporaria();
        Long unidade = criarSupervisorDeTeste(login, senha);
        String token = autenticar(login, senha, 200, false);
        String master = QuarkusTransaction.requiringNew().call(() -> jwt.emitirMasterVerificado(usuarios
                .find("perfil", PerfilUsuario.MASTER).firstResultOptional().orElseThrow()).token());
        try {
            given().auth().oauth2(token).get("/api/estrategias/pedido").then().statusCode(200);
            given().auth().oauth2(master).delete("/api/admin/armazens/{id}", unidade).then().statusCode(409)
                    .body("message", org.hamcrest.Matchers.containsString("dependências"));
            given().auth().oauth2(master).get("/api/admin/armazens/{id}", unidade).then().statusCode(200);
            given().auth().oauth2(token).get("/api/auth/eu").then().statusCode(200).body("login", equalTo(login));
        } finally {
            QuarkusTransaction.requiringNew().run(() -> {
                em.createNativeQuery("select set_config('pontewms.armazem_id', :unidade, true)")
                        .setParameter("unidade", unidade.toString()).getSingleResult();
                em.createNativeQuery("delete from estrategia_pedido where armazem_id = :unidade")
                        .setParameter("unidade", unidade).executeUpdate();
            });
            armazemService.excluir(unidade);
            limparAuditoria(unidade);
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "WMS_TESTE_MVP_DESCARTAVEL", matches = "true")
    void recusaPedidosERecebimentosComCorpoOuItemAusente() {
        String supervisor = tokenDeTeste("WMS_TESTE_UNIDADE_COM_PRODUTOS");
        given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .body("{\"tipo\":\"FISICO\",\"itens\":[null]}")
                .post("/api/pedidos").then().statusCode(422).body("violations", notNullValue());
        given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .body("{\"fornecedor\":\"Fornecedor QA\",\"itens\":[null]}")
                .post("/api/recebimentos").then().statusCode(422).body("violations", notNullValue());
        for (String rota : List.of("/api/pedidos", "/api/recebimentos")) {
            given().auth().oauth2(supervisor).contentType(ContentType.JSON).body("null")
                    .post(rota).then().statusCode(422).body("violations", notNullValue());
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "WMS_TESTE_MVP_DESCARTAVEL", matches = "true")
    void limitaLoginEReautorizacaoEmJanelasIndependentes() {
        String login = "qa-limite-" + UUID.randomUUID();
        String supervisor = tokenDeTeste("WMS_TESTE_UNIDADE_COM_PRODUTOS");
        var credenciais = Map.of("login", login, "senha", "senha-sintetica-de-teste");
        for (int tentativa = 0; tentativa < 8; tentativa++) {
            given().contentType(ContentType.JSON).body(credenciais).post("/api/auth/login").then().statusCode(401);
        }
        var normalizadas = Map.of("login", login.toUpperCase(java.util.Locale.ROOT), "senha", "senha-sintetica-de-teste");
        given().contentType(ContentType.JSON).body(normalizadas).post("/api/auth/admin/login")
                .then().statusCode(429).header("Retry-After", matchesPattern("[1-9][0-9]{0,2}")).body("status", equalTo(429));
        given().contentType(ContentType.JSON).body(Map.of("login", login + "-outra", "senha", "senha-sintetica-de-teste"))
                .post("/api/auth/login").then().statusCode(401);
        for (int tentativa = 0; tentativa < 8; tentativa++) {
            given().auth().oauth2(supervisor).contentType(ContentType.JSON).body(credenciais)
                    .post("/api/recebimentos/1/reabrir").then().statusCode(403);
        }
        given().auth().oauth2(supervisor).contentType(ContentType.JSON).body(credenciais)
                .post("/api/expedicoes/1/reabrir").then().statusCode(429)
                .header("Retry-After", matchesPattern("[1-9][0-9]{0,2}"));
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "WMS_TESTE_MVP_DESCARTAVEL", matches = "true")
    void criacoesOperacionaisRepetemRespostaEListagensFiltramAntesDePaginar() {
        String supervisor = tokenDeTeste("WMS_TESTE_UNIDADE_COM_PRODUTOS");
        String outra = tokenDeTeste("WMS_TESTE_OUTRA_UNIDADE");
        String identificador = UUID.randomUUID().toString().substring(0, 8);
        int medida = given().auth().oauth2(supervisor).get("/api/unidades").then().statusCode(200).extract().path("[0].id");
        int produto = 0;
        for (int numero = 0; numero < 3; numero++) {
            produto = given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                    .body(Map.of("codigo", "PAG-" + identificador + "-" + numero, "nome", "Depósito QA " + identificador,
                            "unidadeMedidaId", medida))
                    .post("/api/produtos").then().statusCode(201).extract().path("id");
        }
        given().auth().oauth2(supervisor).queryParam("busca", "deposito qa " + identificador).queryParam("limite", 2)
                .get("/api/produtos/paginados").then().statusCode(200).body("temMais", equalTo(true))
                .body("registros.size()", equalTo(2)).body("registros[0].id", equalTo(produto));
        given().auth().oauth2(supervisor).queryParam("busca", identificador).queryParam("limite", 2).queryParam("pagina", 1)
                .get("/api/produtos/paginados").then().statusCode(200).body("temMais", equalTo(false))
                .body("registros.size()", equalTo(1));
        given().auth().oauth2(outra).queryParam("busca", identificador).get("/api/produtos/paginados")
                .then().statusCode(200).body("registros.size()", equalTo(0));
        given().auth().oauth2(supervisor).queryParam("limite", 101).get("/api/produtos/paginados").then().statusCode(422);

        var itensEntrada = List.of(Map.of("produtoId", produto, "quantidade", 2, "custoUnitario", 10));
        var recebimento = Map.of("fornecedor", "Fornecedor QA " + identificador, "itens", itensEntrada);
        String chaveEntrada = UUID.randomUUID().toString();
        int entrada = criarComChave(supervisor, "/api/recebimentos", chaveEntrada, recebimento)
                .then().statusCode(201).extract().path("id");
        criarComChave(supervisor, "/api/recebimentos", chaveEntrada, recebimento)
                .then().statusCode(201).body("id", equalTo(entrada));
        criarComChave(supervisor, "/api/recebimentos", UUID.randomUUID().toString(), recebimento)
                .then().statusCode(201).body("id", not(equalTo(entrada)));

        int contagem = given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .body(Map.of("produtoId", produto, "quantidade", 4, "motivo", "Estoque descartável"))
                .post("/api/inventarios").then().statusCode(200).extract().path("id");
        given().auth().oauth2(supervisor).post("/api/inventarios/{id}/aprovar", contagem).then().statusCode(200);
        var itensPedido = List.of(Map.of("produtoId", produto, "quantidade", 1));
        var pedido = Map.of("tipo", "FISICO", "cliente", "São João " + identificador, "itens", itensPedido);
        String chavePedido = UUID.randomUUID().toString();
        int primeiro = criarComChave(supervisor, "/api/pedidos", chavePedido, pedido)
                .then().statusCode(201).extract().path("id");
        String slug = given().auth().oauth2(supervisor).get("/api/auth/eu").then().statusCode(200)
                .extract().path("armazemSlug");
        criarComChave(supervisor, "/api/" + slug + "/pedidos", chavePedido, pedido)
                .then().statusCode(201).header("Location", org.hamcrest.Matchers.endsWith("/api/" + slug + "/pedidos/" + primeiro))
                .body("id", equalTo(primeiro));
        criarComChave(supervisor, "/api/pedidos", chavePedido,
                Map.of("tipo", "FISICO", "cliente", "Outro cliente", "itens", itensPedido))
                .then().statusCode(409);
        int segundo = criarComChave(supervisor, "/api/pedidos", UUID.randomUUID().toString(), pedido)
                .then().statusCode(201).body("id", not(equalTo(primeiro))).extract().path("id");

        given().auth().oauth2(supervisor).get("/api/produtos/{id}", produto)
                .then().statusCode(200).body("saldoReservado", equalTo(2));
        given().auth().oauth2(supervisor).queryParam("busca", "sao joao " + identificador).queryParam("limite", 1)
                .get("/api/pedidos/paginados").then().statusCode(200).body("temMais", equalTo(true))
                .body("registros.id", equalTo(List.of(segundo)));
        given().auth().oauth2(supervisor).queryParam("busca", identificador).queryParam("limite", 1).queryParam("pagina", 1)
                .get("/api/pedidos/reservas/paginadas").then().statusCode(200).body("temMais", equalTo(false))
                .body("registros.id", equalTo(List.of(primeiro)));
    }

    private io.restassured.response.Response criarComChave(String token, String rota, String chave, Object corpo) {
        return given().auth().oauth2(token).contentType(ContentType.JSON)
                .header("Idempotency-Key", chave).body(corpo).post(rota);
    }

    private String completarTrocaSenha(String login, String temporaria, String definitiva) {
        var token = autenticar(login, temporaria, 200, true);
        return given().auth().oauth2(token).contentType(ContentType.JSON).body(Map.of("novaSenha", definitiva))
                .post("/api/auth/alterar-senha").then().statusCode(200).extract().path("token");
    }

    @Test
    void redefinicaoExigeTrocaERevogaCredenciaisAnteriores() {
        String login = "teste-redefinicao-" + UUID.randomUUID();
        String senhaOriginal = senhas.gerarTemporaria();
        String senhaDefinitiva = senhas.gerarTemporaria() + "!";
        Long unidade = criarSupervisorDeTeste(login, senhaOriginal);
        try {
            String tokenOriginal = autenticar(login, senhaOriginal, 200, false);
            String master = QuarkusTransaction.requiringNew().call(() -> jwt.emitirMasterVerificado(usuarios
                    .find("perfil", PerfilUsuario.MASTER).firstResultOptional().orElseThrow()).token());

            given().auth().oauth2(tokenOriginal).post("/api/admin/armazens/{id}/redefinir-senha", unidade)
                    .then().statusCode(403);
            String senhaTemporaria = given().auth().oauth2(master)
                    .post("/api/admin/armazens/{id}/redefinir-senha", unidade)
                    .then().statusCode(200).header("Cache-Control", "no-store")
                    .body("login", equalTo(login)).body("senhaTemporaria", matchesPattern("[A-Za-z0-9]{10}"))
                    .extract().path("senhaTemporaria");

            given().auth().oauth2(tokenOriginal).get("/api/produtos").then().statusCode(401);
            autenticar(login, senhaOriginal, 401, false);
            String tokenTemporario = autenticar(login, senhaTemporaria, 200, true);
            given().auth().oauth2(tokenTemporario).get("/api/produtos").then().statusCode(403);
            given().auth().oauth2(tokenTemporario).contentType(ContentType.JSON)
                    .body(Map.of("novaSenha", senhaTemporaria))
                    .post("/api/auth/alterar-senha").then().statusCode(422);

            String tokenDefinitivo = given().auth().oauth2(tokenTemporario).contentType(ContentType.JSON)
                    .body(Map.of("novaSenha", senhaDefinitiva))
                    .post("/api/auth/alterar-senha").then().statusCode(200)
                    .body("usuario.trocaSenhaObrigatoria", equalTo(false)).extract().path("token");

            given().auth().oauth2(tokenTemporario).get("/api/produtos").then().statusCode(401);
            given().auth().oauth2(tokenDefinitivo).get("/api/produtos").then().statusCode(200);
            autenticar(login, senhaTemporaria, 401, false);
            autenticar(login, senhaDefinitiva, 200, false);
        } finally {
            armazemService.excluir(unidade);
            limparAuditoria(unidade);
        }
    }

    @Test
    void masterExigeSegundoFatorERecuperacaoSoFuncionaUmaVez() throws Exception {
        String login = "teste-master-" + UUID.randomUUID();
        String senha = senhas.gerarTemporaria();
        Long masterId = QuarkusTransaction.requiringNew().call(() -> {
            var usuario = new Usuario();
            usuario.nome = "MASTER temporário de teste";
            usuario.login = login;
            usuario.perfil = PerfilUsuario.MASTER;
            usuario.senhaHash = senhas.gerarHash(senha);
            usuario.criadoEm = LocalDateTime.now();
            usuarios.persist(usuario);
            return usuario.id;
        });
        try {
            String desafio = iniciarMaster(login, senha);
            given().auth().oauth2(desafio).get("/api/admin/historico").then().statusCode(401);
            given().auth().oauth2(desafio).post("/api/auth/admin/mfa/preparar").then().statusCode(200)
                    .body("chaveManual", matchesPattern("[A-Z2-7]{32}"));
            byte[] segredo = QuarkusTransaction.requiringNew().call(() ->
                    totp.decifrar(em.find(MasterMfa.class, masterId).segredoCifrado));
            String codigo = codigoDoApp(segredo);
            var confirmacao = given().auth().oauth2(desafio).contentType(ContentType.JSON).body(Map.of("codigo", codigo))
                    .post("/api/auth/admin/mfa/verificar").then().statusCode(200)
                    .body("codigosRecuperacao.size()", equalTo(8)).extract();
            String sessao = confirmacao.path("sessao.token");
            String recuperacao = confirmacao.path("codigosRecuperacao[0]");
            given().auth().oauth2(sessao).get("/api/admin/historico").then().statusCode(200);

            String novoDesafio = iniciarMaster(login, senha);
            given().auth().oauth2(novoDesafio).post("/api/auth/admin/mfa/preparar").then().statusCode(200)
                    .body("chaveManual", org.hamcrest.Matchers.nullValue());
            verificarCodigo(novoDesafio, codigo, 422);
            verificarCodigo(novoDesafio, recuperacao, 200);
            verificarCodigo(novoDesafio, recuperacao, 422);
        } finally {
            QuarkusTransaction.requiringNew().run(() -> {
                var mfa = em.find(MasterMfa.class, masterId);
                if (mfa != null) em.remove(mfa);
                usuarios.deleteById(masterId);
            });
        }
    }

    @Test
    void auditaOperadoresERejeitaAlteracaoEmOutraUnidade() {
        String login = "teste-operador-" + UUID.randomUUID();
        Long unidade = criarSupervisorDeTeste("teste-supervisor-" + UUID.randomUUID(), senhas.gerarTemporaria());
        String master = QuarkusTransaction.requiringNew().call(() -> jwt.emitirMasterVerificado(usuarios
                .find("perfil", PerfilUsuario.MASTER).firstResultOptional().orElseThrow()).token());
        String base = "/api/admin/armazens/{id}/usuarios";
        try {
            given().auth().oauth2(master).contentType(ContentType.JSON).body(Map.of("login", login, "nome", "Operador de teste"))
                    .post(base, unidade).then().statusCode(201).body("senhaTemporaria", matchesPattern("[A-Za-z0-9]{10}"));
            Integer operadorId = given().auth().oauth2(master).get(base, unidade).then().statusCode(200)
                    .extract().path("find { it.perfil == 'OPERADOR' }.id");
            given().auth().oauth2(master).contentType(ContentType.JSON).body(Map.of("ativo", false))
                    .put(base + "/{usuario}/acesso", unidade, operadorId).then().statusCode(200).body("ativo", equalTo(false));
            given().auth().oauth2(master).contentType(ContentType.JSON).body(Map.of("ativo", true))
                    .put(base + "/{usuario}/acesso", Long.parseLong(System.getenv("WMS_TESTE_OUTRA_UNIDADE")), operadorId)
                    .then().statusCode(404);
            given().auth().oauth2(master).post(base + "/{usuario}/redefinir-senha", unidade, operadorId)
                    .then().statusCode(200).body("senhaTemporaria", matchesPattern("[A-Za-z0-9]{10}"));
            given().auth().oauth2(master).contentType(ContentType.JSON).body(Map.of("ativo", true))
                    .put(base + "/{usuario}/acesso", unidade, operadorId).then().statusCode(200).body("ativo", equalTo(true));
            given().auth().oauth2(master).contentType(ContentType.JSON).body(Map.of("motivo", "Suspensão de teste"))
                    .post("/api/admin/armazens/{id}/suspender", unidade).then().statusCode(200).body("status", equalTo("SUSPENSO"));
            given().auth().oauth2(master).queryParam("unidadeId", unidade).get("/api/admin/historico")
                    .then().statusCode(200).body("eventos.size()", equalTo(5))
                    .body("eventos[0].acao", equalTo("UNIDADE_SUSPENSA"))
                    .body("eventos[0].administradorLogin", org.hamcrest.Matchers.notNullValue())
                    .body("eventos[0].ocorridoEm", org.hamcrest.Matchers.notNullValue())
                    .body("eventos.acao", hasItem("OPERADOR_BLOQUEADO")).body("eventos.usuarioLogin", hasItem(login));
        } finally {
            armazemService.excluir(unidade);
            limparAuditoria(unidade);
        }
    }

    private void limparAuditoria(Long unidade) {
        QuarkusTransaction.requiringNew().run(() -> em.createQuery("delete from AuditoriaAdmin where armazemId = :id")
                .setParameter("id", unidade).executeUpdate());
    }

    private String iniciarMaster(String login, String senha) {
        return given().contentType(ContentType.JSON).body(Map.of("login", login, "senha", senha))
                .post("/api/auth/admin/login").then().statusCode(200).body("mfaPendente", equalTo(true)).extract().path("token");
    }

    private void verificarCodigo(String desafio, String codigo, int status) {
        given().auth().oauth2(desafio).contentType(ContentType.JSON).body(Map.of("codigo", codigo))
                .post("/api/auth/admin/mfa/verificar").then().statusCode(status);
    }

    private String codigoDoApp(byte[] segredo) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA1");
        mac.init(new SecretKeySpec(segredo, "HmacSHA1"));
        byte[] hash = mac.doFinal(ByteBuffer.allocate(8).putLong(Instant.now().getEpochSecond() / 30).array());
        int valor = ByteBuffer.wrap(hash, hash[19] & 15, 4).getInt() & Integer.MAX_VALUE;
        return String.format(Locale.ROOT, "%06d", valor % 1_000_000);
    }

    private String cpfDeTeste() {
        StringBuilder cpf = new StringBuilder(Integer.toString(ThreadLocalRandom.current().nextInt(100_000_000, 1_000_000_000)));
        for (int pesoInicial = 10; pesoInicial <= 11; pesoInicial++) {
            int soma = 0;
            for (int i = 0; i < cpf.length(); i++) soma += (cpf.charAt(i) - '0') * (pesoInicial - i);
            int digito = soma * 10 % 11;
            cpf.append(digito == 10 ? 0 : digito);
        }
        return cpf.toString();
    }

    private Long criarSupervisorDeTeste(String login, String senha) {
        return QuarkusTransaction.requiringNew().call(() -> {
            Armazem armazem = new Armazem();
            armazem.tipo = TipoArmazem.LOJA;
            armazem.tipoDocumento = TipoDocumento.CPF;
            armazem.documento = "%011d".formatted(ThreadLocalRandom.current().nextLong(100_000_000_000L));
            armazem.nome = "Unidade temporária de teste";
            armazem.limiteLicencas = 12;
            armazem.cep = "00000000";
            armazem.logradouro = "Teste";
            armazem.numero = "1";
            armazem.bairro = "Teste";
            armazem.cidade = "Teste";
            armazem.uf = "SP";
            armazem.criadoEm = LocalDateTime.now();
            armazens.persist(armazem);

            Usuario supervisor = new Usuario();
            supervisor.armazem = armazem;
            supervisor.nome = "Supervisor de teste";
            supervisor.login = login;
            supervisor.perfil = PerfilUsuario.SUPERVISOR;
            supervisor.senhaHash = senhas.gerarHash(senha);
            supervisor.criadoEm = LocalDateTime.now();
            usuarios.persist(supervisor);
            return armazem.id;
        });
    }

    private String autenticar(String login, String senha, int status, boolean trocaObrigatoria) {
        var resposta = given().contentType(ContentType.JSON).body(Map.of("login", login, "senha", senha))
                .post("/api/auth/login").then().statusCode(status);
        return status == 200 ? resposta.body("usuario.trocaSenhaObrigatoria", equalTo(trocaObrigatoria))
                .extract().path("token") : null;
    }

    private String tokenDeTeste(String variavel) {
        long id = Long.parseLong(System.getenv(variavel));
        return QuarkusTransaction.requiringNew().call(() -> usuarios
                .find("armazem.id = ?1 and ativo = true order by id", id)
                .firstResultOptional()
                .map(usuario -> jwt.emitir(usuario).token())
                .orElseThrow(() -> new IllegalStateException("Unidade de teste sem usuário ativo: " + id)));
    }
}
