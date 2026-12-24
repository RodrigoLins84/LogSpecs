package logspec;

import static io.restassured.RestAssured.given;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.Map;
import java.util.UUID;
import logspec.motor.RegrasDeExemplo;

/** Pedidos usados por mais de um teste da API. */
public final class Api {

    public static final ObjectMapper JSON = new ObjectMapper();

    private Api() {
    }

    /** As regras do exemplo, com um nome único: o banco é o mesmo para todos os testes. */
    public static ObjectNode regras() {
        try {
            ObjectNode regras = (ObjectNode) JSON.readTree(Files.readString(RegrasDeExemplo.ARQUIVO));
            return regras.put("nome", "teste-" + UUID.randomUUID());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static ValidatableResponse enviarJson(String endereco, Object corpo) {
        return given().contentType(ContentType.JSON)
                .body(corpo instanceof String texto ? texto : JSON.valueToTree(corpo).toString())
                .when().post(endereco).then();
    }

    /** @return o id da versão 1 */
    public static String criarConjunto(ObjectNode regras) {
        return enviarJson("/api/conjuntos", Map.of("regras", regras)).statusCode(201).extract().path("id");
    }
}
