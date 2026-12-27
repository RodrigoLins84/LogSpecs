package logspec.assistente;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.hasKey;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import java.util.HashMap;
import java.util.Map;
import logspec.Api;
import logspec.BancoDeTeste;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@QuarkusTest
@WithTestResource(BancoDeTeste.class)
class AssistenteRecursoTest {

    private static final String PROBLEMA = "application/problem+json";

    private final LmStudioFalso falso = new LmStudioFalso();

    @AfterEach
    void fechar() {
        falso.close();
    }

    @Test
    void guardaOEnderecoArrumadoEOModelo() {
        configurar("  " + falso.endereco() + "/ ", "google/gemma-4-12b").statusCode(200)
                .body("endereco", equalTo(falso.endereco()));
        given().get("/api/assistente/configuracao").then().statusCode(200)
                .body("endereco", equalTo(falso.endereco())).body("modelo", equalTo("google/gemma-4-12b"));

        configurar(falso.endereco(), " ").statusCode(200);
        given().get("/api/assistente/configuracao").then().statusCode(200).body("$", not(hasKey("modelo")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "localhost:1234", "file:///etc/passwd", "ftp://h/v1", "http://", "http:///v1",
        "http://a b/v1", "http://h:99999/v1", "http://u:s@h/v1", "http://h/v1?a=1", "http://h/v1#x"})
    void recusaEnderecoInvalidoEMantemOAnterior(String endereco) {
        configurar(falso.endereco(), null).statusCode(200);

        configurar(endereco, null).statusCode(400).contentType(PROBLEMA).body("detail", containsString("ndereço"));

        given().get("/api/assistente/configuracao").then().body("endereco", equalTo(falso.endereco()));
    }

    @Test
    void recusaPedidoSemEndereco() {
        gravar("{}").statusCode(400);
        gravar("{\"endereco\": \"http://h/v1\", \"senha\": \"x\"}").statusCode(400);
        gravar("{\"endereco\": \"http://h/v1\", \"modelo\": \"a\\u0000\"}").statusCode(400);
    }

    @Test
    void listaOsModelosDoEnderecoGravado() {
        configurar(falso.endereco(), null);
        given().get("/api/assistente/modelos").then().statusCode(200)
                .body("modelos", contains("google/gemma-4-12b", "google/gemma-3-1b"));
    }

    @Test
    void desligadoRespondeOQueFazerEORestoFunciona() {
        configurar(falso.endereco(), "m");
        falso.close();

        given().get("/api/assistente/modelos").then().statusCode(502).contentType(PROBLEMA)
                .body("detail", containsString("inicie o servidor local"));

        given().get("/q/health").then().statusCode(200);
        Api.analisar(Api.criarConjunto(Api.regras()), Api.logDeExemplo());
    }

    @Test
    void demoraRespondeComOLimite() {
        falso.aoListar(falso.silencio());
        configurar(falso.endereco(), "m");
        given().get("/api/assistente/modelos").then().statusCode(504).contentType(PROBLEMA);
    }

    static ValidatableResponse configurar(String endereco, String modelo) {
        Map<String, String> corpo = new HashMap<>();
        corpo.put("endereco", endereco);
        corpo.put("modelo", modelo);
        return gravar(Api.JSON.valueToTree(corpo).toString());
    }

    private static ValidatableResponse gravar(String corpo) {
        return given().contentType(ContentType.JSON).body(corpo).put("/api/assistente/configuracao").then();
    }
}
