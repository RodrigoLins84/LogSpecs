package logspec;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/** O cliente TypeScript sai deste documento. */
@QuarkusTest
@WithTestResource(BancoDeTeste.class)
class OpenApiTest {

    @Test
    void descreveTodosOsEndpointsComRespostaENomeUnico() throws Exception {
        String documento = given().queryParam("format", "json").get("/q/openapi").then().statusCode(200)
                .extract().asString();
        Files.writeString(Path.of("target/openapi.json"), documento); // para examinar à mão
        Set<String> descritos = new TreeSet<>();
        Set<String> nomes = new HashSet<>();
        for (Map.Entry<String, JsonNode> caminho : Api.JSON.readTree(documento).get("paths").properties()) {
            for (Map.Entry<String, JsonNode> operacao : caminho.getValue().properties()) {
                if (!Set.of("get", "post", "put", "delete").contains(operacao.getKey())) {
                    continue;
                }
                String nome = operacao.getKey().toUpperCase() + " " + caminho.getKey();
                descritos.add(nome);
                assertTrue(nomes.add(operacao.getValue().path("operationId").asText()), "operationId de " + nome);
                assertTrue(operacao.getValue().hasNonNull("summary"), "summary de " + nome);
                boolean responde = operacao.getValue().get("responses").properties().stream()
                        .anyMatch(r -> r.getKey().equals("204") || r.getKey().startsWith("2")
                                && !r.getValue().path("content").isEmpty());
                assertTrue(responde, "resposta de " + nome);
            }
        }
        assertEquals(new TreeSet<>(Set.of(
                "GET /api/conjuntos",
                "POST /api/conjuntos",
                "GET /api/conjuntos/{id}/versoes",
                "POST /api/conjuntos/{id}/versoes",
                "GET /api/conjuntos/{id}/versoes/{numero}",
                "POST /api/regras/validar",
                "POST /api/regras/testar",
                "POST /api/regras/sugerir-heartbeat",
                "GET /api/analises",
                "POST /api/analises",
                "GET /api/analises/{id}",
                "DELETE /api/analises/{id}",
                "POST /api/analises/{id}/reprocessar",
                "GET /api/analises/{id}/eventos",
                "GET /api/analises/{id}/eventos/{eventoId}",
                "GET /api/analises/{id}/relatorio",
                "GET /api/analises/{id}/heartbeats")), descritos);
    }
}
