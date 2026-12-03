package mini.system.wms.resource;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.notNullValue;

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import jakarta.inject.Inject;
import jakarta.persistence.LockModeType;
import mini.system.wms.repository.UsuarioRepository;
import mini.system.wms.security.JwtService;

/** Verifica as rotas operacionais com autenticação e RLS na loja de teste. */
@QuarkusTest
@TestProfile(IsolamentoArmazemResourceTest.Autenticado.class)
@EnabledIfEnvironmentVariable(named = "WMS_TESTE_MVP_DESCARTAVEL", matches = "true")
@EnabledIfEnvironmentVariable(named = "WMS_TESTE_OUTRA_UNIDADE", matches = "[0-9]+")
class WmsResourceTest {

    @Inject UsuarioRepository usuarios;
    @Inject JwtService jwt;
    private String token;

    @BeforeEach
    void autenticar() {
        long unidade = Long.parseLong(System.getenv("WMS_TESTE_OUTRA_UNIDADE"));
        token = QuarkusTransaction.requiringNew().call(() -> usuarios.findSupervisor(unidade, LockModeType.NONE)
                .map(usuario -> jwt.emitir(usuario).token()).orElseThrow());
    }

    private RequestSpecification requisicao() {
        return given().auth().oauth2(token);
    }

    private static String uniq() {
        return Long.toString(System.nanoTime(), 36);
    }

    // AC-1: sigla duplicada -> 409; válida -> 201
    @Test
    void ac1_unidadeDuplicadaRetorna409EValidaRetorna201() {
        String sigla = ("S" + uniq());
        if (sigla.length() > 10) {
            sigla = sigla.substring(0, 10);
        }

        requisicao().contentType(ContentType.JSON)
                .body(Map.of("sigla", sigla, "descricao", "Teste"))
                .when().post("/api/unidades")
                .then().statusCode(201)
                .body("id", notNullValue())
                .body("sigla", equalTo(sigla))
                .body("ativo", equalTo(true));

        requisicao().contentType(ContentType.JSON)
                .body(Map.of("sigla", sigla, "descricao", "Duplicada"))
                .when().post("/api/unidades")
                .then().statusCode(409)
                .body("status", equalTo(409));
    }

    // AC-14: sigla em branco -> 422 com violations
    @Test
    void ac14_siglaEmBrancoRetorna422ComViolations() {
        requisicao().contentType(ContentType.JSON)
                .body(Map.of("sigla", "", "descricao", "Invalida"))
                .when().post("/api/unidades")
                .then().statusCode(422)
                .body("status", equalTo(422))
                .body("violations", notNullValue())
                .body("violations.size()", greaterThanOrEqualTo(1));
    }

    // AC-2: unidadeMedidaId inexistente -> 404; válido -> 201 com saldos zerados
    // AC-3: resposta expõe apenas os três saldos calculados (sem campos crus editáveis)
    @Test
    void ac2_ac3_produtoComUnidadeInexistente404EValido201ComSaldosZerados() {
        requisicao().contentType(ContentType.JSON)
                .body(Map.of("codigo", "P" + uniq(), "nome", "Produto X", "unidadeMedidaId", 999999999))
                .when().post("/api/produtos")
                .then().statusCode(404)
                .body("status", equalTo(404));

        String sigla = ("U" + uniq());
        if (sigla.length() > 10) {
            sigla = sigla.substring(0, 10);
        }
        Integer unidadeId = requisicao().contentType(ContentType.JSON)
                .body(Map.of("sigla", sigla, "descricao", "Unidade"))
                .when().post("/api/unidades")
                .then().statusCode(201)
                .extract().path("id");

        requisicao().contentType(ContentType.JSON)
                .body(Map.of("codigo", "P" + uniq(), "nome", "Produto X", "unidadeMedidaId", unidadeId))
                .when().post("/api/produtos")
                .then().statusCode(201)
                .body("saldoFisico", equalTo(0))
                .body("saldoReservado", equalTo(0))
                .body("saldoDisponivel", equalTo(0));
    }

    // AC-11: estratégia de pedido GET/PUT
    @Test
    void ac11_estrategiaPedidoGetEPut() {
        var anterior = requisicao().get("/api/estrategias/pedido").then().statusCode(200)
                .body("modoBaixa", notNullValue()).body("prefixoFisico", notNullValue()).extract().as(Map.class);

        try {
            requisicao().contentType(ContentType.JSON)
                    .body(Map.of(
                            "modoBaixa", "BAIXA_DIRETA",
                            "prefixoFisico", "LJ",
                            "prefixoVirtual", "PV",
                            "numeroInicialFisico", 2000,
                            "numeroInicialVirtual", 3000,
                            "incremento", 5,
                            "numeracaoAutomaticaAtiva", true))
                    .when().put("/api/estrategias/pedido")
                    .then().statusCode(200)
                    .body("modoBaixa", equalTo("BAIXA_DIRETA"))
                    .body("numeroInicialFisico", equalTo(2000))
                    .body("incremento", equalTo(5));

            requisicao().when().get("/api/estrategias/pedido")
                    .then().statusCode(200)
                    .body("modoBaixa", equalTo("BAIXA_DIRETA"))
                    .body("incremento", equalTo(5));
        } finally {
            requisicao().contentType(ContentType.JSON).body(anterior)
                    .put("/api/estrategias/pedido").then().statusCode(200);
        }
    }

    // AC-10: lista de alertas (não lidos) acessível
    @Test
    void ac10_alertasListagem() {
        requisicao().when().get("/api/alertas")
                .then().statusCode(200);

        requisicao().when().get("/api/alertas/produtos-baixo-estoque")
                .then().statusCode(200);
    }
}
