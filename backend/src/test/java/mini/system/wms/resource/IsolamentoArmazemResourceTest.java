package mini.system.wms.resource;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;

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
    void doisOperadoresCompartilhamConferenciaComRepeticaoEInventarioIsolado() {
        String supervisor = tokenDeTeste("WMS_TESTE_UNIDADE_COM_PRODUTOS");
        String outraUnidade = tokenDeTeste("WMS_TESTE_OUTRA_UNIDADE");
        given().get("/q/health/ready").then().statusCode(200).body("status", equalTo("UP"));
        String login = "mvp-operador-" + UUID.randomUUID();
        String temporaria = given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .body(Map.of("nome", "Operador QA", "login", login, "permissoesTelas", List.of("RECEBIMENTOS", "ESTOQUE")))
                .post("/api/usuarios").then().statusCode(201).extract().path("senhaTemporaria");
        String operador = completarTrocaSenha(login, temporaria, senhas.gerarTemporaria() + "!");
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

        conferirSaidaPorVolumes(supervisor, operador, outraUnidade, produto, ean);
    }

    private void conferirSaidaPorVolumes(String supervisor, String operador, String outraUnidade, int produto, String ean) {
        int pedido = given().auth().oauth2(supervisor).contentType(ContentType.JSON)
                .body(Map.of("tipo", "FISICO", "itens", List.of(Map.of("produtoId", produto, "quantidade", 3))))
                .post("/api/pedidos").then().statusCode(201).extract().path("id");
        int expedicao = given().auth().oauth2(supervisor).contentType(ContentType.JSON).body(Map.of("pedidoId", pedido))
                .post("/api/expedicoes").then().statusCode(201).extract().path("id");
        String separacao = "/api/expedicoes/coletor/separacao/" + pedido;
        for (int i = 0; i < 3; i++) {
            given().auth().oauth2(supervisor).contentType(ContentType.JSON).body(Map.of("codigo", ean))
                    .post(separacao + "/ler").then().statusCode(200);
        }
        given().auth().oauth2(supervisor).contentType(ContentType.JSON).post(separacao + "/concluir").then().statusCode(204);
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

        String saida = "/api/expedicoes/coletor/expedicao/" + expedicao;
        given().auth().oauth2(supervisor).contentType(ContentType.JSON).post(saida + "/concluir").then().statusCode(409);
        given().auth().oauth2(supervisor).contentType(ContentType.JSON).body(Map.of("codigo", ean))
                .post(saida + "/ler").then().statusCode(422);
        given().auth().oauth2(supervisor).contentType(ContentType.JSON).body(Map.of("codigo", etiqueta))
                .post(saida + "/ler").then().statusCode(200).body("checkout.volumes[0].codigo", equalTo(etiqueta));
        given().auth().oauth2(supervisor).contentType(ContentType.JSON).post(saida + "/concluir").then().statusCode(204);
        given().auth().oauth2(supervisor).get("/api/produtos/{id}", produto).then().statusCode(200).body("saldoFisico", equalTo(0));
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
