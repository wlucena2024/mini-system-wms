package mini.system.wms.resource;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.notNullValue;

import java.sql.DriverManager;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;

/**
 * Testes de integração (@QuarkusTest + RestAssured) cobrindo as ACs da FEAT-002.
 * Exigem um PostgreSQL acessível (wms_db/wms_user) ou Dev Services. Em ambientes
 * sem banco, estes testes são a limitação de ambiente registrada nos findings;
 * os testes unitários puros são o gate obrigatório.
 *
 * Nota: usa siglas/códigos com sufixo aleatório para não colidir com dados de
 * execuções anteriores (schema generation=update não limpa tabelas).
 */
@QuarkusTest
@EnabledIf("databaseReachable")
class WmsResourceTest {

    /**
     * Pré-condição de ambiente: só executa os testes de integração quando o
     * PostgreSQL configurado está acessível com as credenciais configuradas.
     * Em ambientes sem o banco (ex.: o banco é provisionado em outra máquina),
     * os testes são PULADOS (não falham) — os testes unitários puros continuam
     * sendo o gate obrigatório. Não altera application.properties.
     */
    static boolean databaseReachable() {
        String url = System.getenv().getOrDefault("WMS_DB_URL", "jdbc:postgresql://localhost:5432/wms_db");
        String user = System.getenv().getOrDefault("WMS_DB_USER", "wms_user");
        String password = System.getenv().getOrDefault("WMS_DB_PASSWORD", "mara3595");
        try (var ignored = DriverManager.getConnection(url, user, password)) {
            return true;
        } catch (Exception e) {
            return false;
        }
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

        given().contentType(ContentType.JSON)
                .body(Map.of("sigla", sigla, "descricao", "Teste"))
                .when().post("/api/unidades")
                .then().statusCode(201)
                .body("id", notNullValue())
                .body("sigla", equalTo(sigla))
                .body("ativo", equalTo(true));

        given().contentType(ContentType.JSON)
                .body(Map.of("sigla", sigla, "descricao", "Duplicada"))
                .when().post("/api/unidades")
                .then().statusCode(409)
                .body("status", equalTo(409));
    }

    // AC-14: sigla em branco -> 422 com violations
    @Test
    void ac14_siglaEmBrancoRetorna422ComViolations() {
        given().contentType(ContentType.JSON)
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
        given().contentType(ContentType.JSON)
                .body(Map.of("codigo", "P" + uniq(), "nome", "Produto X", "unidadeMedidaId", 999999999))
                .when().post("/api/produtos")
                .then().statusCode(404)
                .body("status", equalTo(404));

        String sigla = ("U" + uniq());
        if (sigla.length() > 10) {
            sigla = sigla.substring(0, 10);
        }
        Integer unidadeId = given().contentType(ContentType.JSON)
                .body(Map.of("sigla", sigla, "descricao", "Unidade"))
                .when().post("/api/unidades")
                .then().statusCode(201)
                .extract().path("id");

        given().contentType(ContentType.JSON)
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
        given().when().get("/api/estrategias/pedido")
                .then().statusCode(200)
                .body("modoBaixa", notNullValue())
                .body("prefixoFisico", notNullValue());

        given().contentType(ContentType.JSON)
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

        given().when().get("/api/estrategias/pedido")
                .then().statusCode(200)
                .body("modoBaixa", equalTo("BAIXA_DIRETA"))
                .body("incremento", equalTo(5));

        // restaura o default para não afetar outros testes/execuções
        given().contentType(ContentType.JSON)
                .body(Map.of(
                        "modoBaixa", "RESERVA",
                        "prefixoFisico", "LJ",
                        "prefixoVirtual", "PV",
                        "numeroInicialFisico", 1000,
                        "numeroInicialVirtual", 1000,
                        "incremento", 1,
                        "numeracaoAutomaticaAtiva", true))
                .when().put("/api/estrategias/pedido")
                .then().statusCode(200);
    }

    // AC-10: lista de alertas (não lidos) acessível
    @Test
    void ac10_alertasListagem() {
        given().when().get("/api/alertas")
                .then().statusCode(200);

        given().when().get("/api/alertas/produtos-baixo-estoque")
                .then().statusCode(200);
    }
}
