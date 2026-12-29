package logspec.continuo;

import static io.restassured.RestAssured.given;
import static logspec.Api.alterarJson;
import static logspec.Api.enviarJson;
import static logspec.Api.regras;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import java.util.Map;
import java.util.UUID;
import logspec.BancoDeTeste;
import org.junit.jupiter.api.Test;

@QuarkusTest
@WithTestResource(BancoDeTeste.class)
class TiposDeLogRecursoTest {

    private static final String TIPOS = "/api/tipos-de-log";

    @Test
    void criaAlteraListaEExclui() {
        ObjectNode regras = regras();
        String conjunto = conjunto(regras);
        String nome = "tipo-" + UUID.randomUUID();
        String id = enviarJson(TIPOS, Map.of("nome", "  " + nome + " ", "descricao", " ", "conjuntoId", conjunto))
                .statusCode(201)
                .body("nome", equalTo(nome)).body("descricao", nullValue())
                .body("conjunto.nome", equalTo(regras.get("nome").asText()))
                .extract().path("id");

        String outro = conjunto(regras());
        alterarJson(TIPOS + "/" + id, Map.of("nome", nome, "descricao", "Das placas", "conjuntoId", outro))
                .statusCode(200).body("descricao", equalTo("Das placas")).body("conjunto.id", equalTo(outro));
        given().get(TIPOS).then().statusCode(200)
                .body("find { it.id == '" + id + "' }.conjunto.id", equalTo(outro));

        given().delete(TIPOS + "/" + id).then().statusCode(204);
        given().get(TIPOS).then().body("id", not(hasItem(id)));
        given().delete(TIPOS + "/" + id).then().statusCode(404);
        alterarJson(TIPOS + "/" + id, Map.of("nome", nome, "conjuntoId", outro)).statusCode(404);
    }

    @Test
    void nomeRepetidoDizOCampo() {
        String conjunto = conjunto(regras());
        String nome = "tipo-" + UUID.randomUUID();
        enviarJson(TIPOS, Map.of("nome", nome, "conjuntoId", conjunto)).statusCode(201);
        enviarJson(TIPOS, Map.of("nome", nome, "conjuntoId", conjunto)).statusCode(409)
                .contentType("application/problem+json")
                .body("campo", equalTo("nome")).body("detail", containsString(nome));

        String outro = enviarJson(TIPOS, Map.of("nome", nome + "-2", "conjuntoId", conjunto)).extract().path("id");
        alterarJson(TIPOS + "/" + outro, Map.of("nome", nome, "conjuntoId", conjunto)).statusCode(409)
                .body("campo", equalTo("nome"));
    }

    @Test
    void nadaErradoPassaEmSilencio() {
        String conjunto = conjunto(regras());
        enviarJson(TIPOS, "").statusCode(400);
        recusado(Map.of("conjuntoId", conjunto), "nome");
        recusado(Map.of("nome", "  ", "conjuntoId", conjunto), "nome");
        recusado(Map.of("nome", "a\0b", "conjuntoId", conjunto), "nome");
        recusado(Map.of("nome", "a".repeat(81), "conjuntoId", conjunto), "nome");
        recusado(Map.of("nome", "a", "descricao", "a\0b", "conjuntoId", conjunto), "descricao");
        recusado(Map.of("nome", "a"), "conjuntoId");
        recusado(Map.of("nome", "a", "conjuntoId", UUID.randomUUID().toString()), "conjuntoId");
        enviarJson(TIPOS, Map.of("nome", "a", "conjuntoId", conjunto, "extra", 1)).statusCode(400)
                .body("detail", containsString("extra"));
    }

    private static void recusado(Map<String, String> pedido, String campo) {
        enviarJson(TIPOS, pedido).statusCode(400).body("campo", equalTo(campo));
    }

    private static String conjunto(ObjectNode regras) {
        return enviarJson("/api/conjuntos", Map.of("regras", regras)).statusCode(201).extract().path("conjuntoId");
    }
}
