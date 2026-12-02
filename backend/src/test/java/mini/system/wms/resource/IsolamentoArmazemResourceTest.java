package mini.system.wms.resource;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;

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
        String sigla = "U" + UUID.randomUUID().toString().substring(0, 6);
        int medida = given().auth().oauth2(token).contentType(ContentType.JSON)
                .body(Map.of("sigla", sigla, "descricao", "Unidade QA"))
                .post("/api/unidades").then().statusCode(201).extract().path("id");
        return given().auth().oauth2(token).contentType(ContentType.JSON)
                .body(Map.of("codigo", sku, "nome", sku, "unidadeMedidaId", medida))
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
        given().auth().oauth2(supervisor).post(checkout + "/concluir").then().statusCode(200);
        String saida = "/api/expedicoes/coletor/expedicao/" + expedicao;
        given().auth().oauth2(supervisor).contentType(ContentType.JSON).body(Map.of("codigo", etiqueta))
                .post(saida + "/ler").then().statusCode(200);
        given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .post(saida + "/concluir").then().statusCode(204);
        var estoque = given().auth().oauth2(supervisor).queryParam("produtoId", produto).get("/api/lotes")
                .then().statusCode(200).body("lote", equalTo(List.of("LONGO"))).extract();
        given().auth().oauth2(supervisor).get("/api/lotes/historico").then().statusCode(200)
                .body("find { it.saldoId == " + saldoReservado + " && it.tipo == 'EXPEDICAO' }.quantidade", equalTo(-1));
        int saldoLongo = estoque.path("[0].saldoId");
        conferirOperacoesPorLote(supervisor, outraUnidade, produto, pedido, sku, saldoReservado, saldoLongo, validadeLonga);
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
        int transferencia = given().auth().oauth2(origem).contentType(ContentType.JSON)
                .body(Map.of("destinoId", destinoId, "produtoId", produto, "saldoLoteId", saldoLongo, "quantidade", 2))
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
        int expedicao = given().auth().oauth2(supervisor).contentType(ContentType.JSON).body(Map.of("pedidoId", pedido))
                .post("/api/expedicoes").then().statusCode(201).extract().path("id");
        String separacao = "/api/expedicoes/coletor/separacao/" + pedido;
        int responsavel = given().auth().oauth2(supervisor).get("/api/auth/eu").then().statusCode(200).extract().path("id");
        given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .body(Map.of("usuarioId", responsavel, "prioridade", 2))
                .put("/api/fila-operacional/{pedido}/SEPARACAO", pedido).then().statusCode(204);
        given().auth().oauth2(supervisor).queryParam("minhas", true).get("/api/fila-operacional")
                .then().statusCode(200).body("find { it.pedidoId == " + pedido + " }.prioridade", equalTo(2));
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
        given().auth().oauth2(supervisor).post(checkout + "/concluir").then().statusCode(200);

        given().auth().oauth2(supervisor).get("/api/dashboard/pedidos/CONFERIDOS").then().statusCode(200)
                .body("pedidos.find { it.id == " + pedido + " }.processadas", equalTo(3));
        given().auth().oauth2(supervisor).get("/api/dashboard/pedidos/EXPEDIDOS").then().statusCode(200)
                .body("pedidos.id", not(hasItem(pedido)));
        var trackingAntes = given().auth().oauth2(supervisor).get("/api/dashboard/pedidos")
                .then().statusCode(200).extract();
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

    private void validarPosExpedicao(String supervisor, String outraUnidade, int pedido, int expedicao, int produto) {
        int carga = given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .body(Map.of("transportadora", "Transportadora QA", "rastreio", "QA-01", "expedicoes", List.of(expedicao)))
                .post("/api/cargas").then().statusCode(200).extract().as(Integer.class);
        given().auth().oauth2(outraUnidade).get("/api/cargas/{id}", carga).then().statusCode(404);
        given().auth().oauth2(supervisor).get("/api/cargas/pedidos/{id}", pedido).then().statusCode(200)
                .body("cargaId", equalTo(carga));
        for (String evento : List.of("COLETA", "OCORRENCIA", "ENTREGA")) {
            given().auth().oauth2(supervisor).contentType(ContentType.JSON).body(Map.of("evento", evento, "observacao", "Registro QA"))
                    .post("/api/cargas/{id}/eventos", carga).then().statusCode(200);
        }
        given().auth().oauth2(supervisor).get("/api/cargas/{id}", carga).then().statusCode(200)
                .body("carga.estado", equalTo("ENTREGUE")).body("carga.volumes", equalTo(1)).body("eventos.size()", equalTo(3));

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
