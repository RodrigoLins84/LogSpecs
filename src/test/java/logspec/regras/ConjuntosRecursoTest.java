package logspec.regras;

import static io.restassured.RestAssured.given;
import static logspec.Api.JSON;
import static logspec.Api.enviarJson;
import static logspec.Api.regras;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.path.json.JsonPath;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import logspec.BancoDeTeste;
import org.junit.jupiter.api.Test;

@QuarkusTest
@WithTestResource(BancoDeTeste.class)
class ConjuntosRecursoTest {

    @Test
    void criaSalvaEConsultaVersoes() throws Exception {
        ObjectNode regras = regras();
        Map<String, Object> layout = Map.of("regras", Map.of("x", 10));
        JsonPath criada = enviarJson("/api/conjuntos",
                Map.of("regras", regras, "layout", layout, "comentario", "primeira"))
                .statusCode(201).body("numero", equalTo(1)).extract().jsonPath();
        String versoes = "/api/conjuntos/" + criada.getString("conjuntoId") + "/versoes";

        String nomeNovo = "renomeado-" + UUID.randomUUID();
        enviarJson(versoes, Map.of("versaoBase", 1, "regras", regras.deepCopy().put("nome", nomeNovo)))
                .statusCode(201).body("numero", equalTo(2));

        given().get(versoes).then().statusCode(200).body("numero", contains(2, 1));
        String primeira = given().get(versoes + "/1").then().statusCode(200)
                .body("comentario", equalTo("primeira")).body("layout.regras.x", equalTo(10))
                .extract().asString();
        assertEquals(regras, JSON.readTree(primeira).get("regras"));
        given().get("/api/conjuntos").then().statusCode(200)
                .body("nome", hasItem(nomeNovo))
                .body("find { it.nome == '" + nomeNovo + "' }.versaoAtual.numero", equalTo(2));
    }

    @Test
    void versaoBaseAntigaRecebeConflito() {
        ObjectNode regras = regras();
        String versoes = "/api/conjuntos/" + criar(regras) + "/versoes";
        enviarJson(versoes, Map.of("versaoBase", 1, "regras", regras)).statusCode(201);

        enviarJson(versoes, Map.of("versaoBase", 1, "regras", regras)).statusCode(409)
                .contentType("application/problem+json")
                .body("status", equalTo(409)).body("detail", containsString("a versão atual é a 2"));
        enviarJson(versoes, Map.of("versaoBase", 3, "regras", regras)).statusCode(409);
    }

    @Test
    void deVariasGravacoesSimultaneasSoUmaVence() throws Exception {
        ObjectNode regras = regras();
        String versoes = "/api/conjuntos/" + criar(regras) + "/versoes";
        Callable<Integer> gravar =
                () -> enviarJson(versoes, Map.of("versaoBase", 1, "regras", regras)).extract().statusCode();

        try (ExecutorService threads = Executors.newFixedThreadPool(6)) {
            List<Integer> situacoes = threads.invokeAll(IntStream.range(0, 6).mapToObj(i -> gravar).toList()).stream()
                    .map(Future::resultNow).sorted().toList();
            assertEquals(List.of(201, 409, 409, 409, 409, 409), situacoes);
        }
    }

    @Test
    void nomeRepetidoRecebeConflito() {
        ObjectNode regras = regras();
        criar(regras);

        enviarJson("/api/conjuntos", Map.of("regras", regras)).statusCode(409)
                .body("detail", containsString("Já existe um conjunto"));

        ObjectNode outra = regras();
        enviarJson("/api/conjuntos/" + criar(outra) + "/versoes", Map.of("versaoBase", 1, "regras", regras))
                .statusCode(409).body("detail", containsString("Já existe um conjunto"));
    }

    @Test
    void regrasInvalidasDevolvemOCaminhoDeCadaErro() {
        ObjectNode regras = regras();
        ((ObjectNode) regras.at("/heartbeats/0")).put("regra", "nao_existe");

        enviarJson("/api/conjuntos", Map.of("regras", regras)).statusCode(400)
                .contentType("application/problem+json")
                .body("erros.caminho", hasItem("heartbeats[0].regra"))
                .body("erros.codigo", hasItem("REFERENCIA_INEXISTENTE"));
    }

    @Test
    void nadaErradoNoPedidoPassaEmSilencio() {
        enviarJson("/api/conjuntos", "").statusCode(400);
        enviarJson("/api/conjuntos", "{}").statusCode(400).body("detail", containsString("regras"));
        enviarJson("/api/conjuntos", "{").statusCode(400).contentType("application/problem+json");
        enviarJson("/api/conjuntos", "{\"regras\":{\"nome\":\"a\",\"nome\":\"b\"}}").statusCode(400)
                .body("detail", containsString("Duplicate field"));
        enviarJson("/api/conjuntos", Map.of("regras", regras(), "coment", "x")).statusCode(400)
                .body("detail", containsString("coment"));
        ObjectNode comNulo = regras();
        ((ObjectNode) comNulo.at("/regras/0")).put("nome", "a\0b");
        enviarJson("/api/conjuntos", Map.of("regras", comNulo)).statusCode(400)
                .body("erros[0].caminho", equalTo("regras[0].nome"));
        enviarJson("/api/conjuntos", Map.of("regras", regras(), "comentario", "a\0b")).statusCode(400);
    }

    @Test
    void enderecosInexistentes() {
        String nenhum = "/api/conjuntos/" + UUID.randomUUID() + "/versoes";
        given().get(nenhum).then().statusCode(404).contentType("application/problem+json");
        given().get(nenhum + "/1").then().statusCode(404);
        given().get("/api/conjuntos/nao-e-uuid/versoes").then().statusCode(404);
        enviarJson(nenhum, Map.of("versaoBase", 1, "regras", regras())).statusCode(404);
    }

    private static String criar(ObjectNode regras) {
        return enviarJson("/api/conjuntos", Map.of("regras", regras)).statusCode(201).extract().path("conjuntoId");
    }
}
