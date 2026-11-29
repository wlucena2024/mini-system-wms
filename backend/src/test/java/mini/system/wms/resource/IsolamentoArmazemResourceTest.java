package mini.system.wms.resource;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import io.restassured.http.ContentType;
import mini.system.wms.entity.Armazem;
import mini.system.wms.entity.Usuario;
import mini.system.wms.entity.enums.PerfilUsuario;
import mini.system.wms.entity.enums.TipoArmazem;
import mini.system.wms.entity.enums.TipoDocumento;
import mini.system.wms.repository.ArmazemRepository;
import mini.system.wms.repository.UsuarioRepository;
import mini.system.wms.security.JwtService;
import mini.system.wms.security.SenhaService;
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
    }

    @Test
    void redefinicaoExigeTrocaERevogaCredenciaisAnteriores() {
        String login = "teste-redefinicao-" + UUID.randomUUID();
        String senhaOriginal = senhas.gerarTemporaria();
        String senhaDefinitiva = senhas.gerarTemporaria() + "!";
        Long unidade = criarSupervisorDeTeste(login, senhaOriginal);
        try {
            String tokenOriginal = autenticar(login, senhaOriginal, 200, false);
            String master = QuarkusTransaction.requiringNew().call(() -> jwt.emitir(usuarios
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
        }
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
