package logspec;

import static io.restassured.RestAssured.given;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.locks.LockSupport;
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

    public static ValidatableResponse alterarJson(String endereco, Object corpo) {
        return given().contentType(ContentType.JSON).body(JSON.valueToTree(corpo).toString())
                .when().put(endereco).then();
    }

    public static ValidatableResponse enviarLog(String versao, String data, String nome, byte[] conteudo) {
        return given().multiPart("arquivos", nome, conteudo)
                .multiPart("versaoRegrasId", versao).multiPart("dataReferencia", data)
                .when().post("/api/analises").then();
    }

    /** Envia, espera concluir e devolve o id da análise. */
    public static String analisar(String versao, byte[] conteudo) {
        String id = enviarLog(versao, "2026-09-08", "syslog", conteudo).statusCode(202).extract().path("id");
        esperar(id, "CONCLUIDA");
        return id;
    }

    public static byte[] logDeExemplo() {
        try {
            return Files.readAllBytes(Path.of("examples/syslog-orangepi.log"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static void esperar(String analise, String situacao) {
        long limite = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        String atual;
        do {
            atual = given().get("/api/analises/" + analise).then().statusCode(200).extract().path("situacao");
            if (atual.equals(situacao)) {
                return;
            }
            if (atual.equals("CONCLUIDA") || atual.equals("FALHOU")) {
                break;
            }
            LockSupport.parkNanos(Duration.ofMillis(20).toNanos());
        } while (System.nanoTime() < limite);
        throw new AssertionError("Esperava " + situacao + ", mas a análise está em " + atual);
    }

    /** @return o id de um tipo de log com um conjunto de regras só dele */
    public static String criarTipoDeLog() {
        String conjunto = enviarJson("/api/conjuntos", Map.of("regras", regras())).statusCode(201)
                .extract().path("conjuntoId");
        return enviarJson("/api/tipos-de-log", Map.of("nome", "tipo-" + UUID.randomUUID(), "conjuntoId", conjunto))
                .statusCode(201).extract().path("id");
    }

    /** @return o id da versão 1 */
    public static String criarConjunto(ObjectNode regras) {
        return enviarJson("/api/conjuntos", Map.of("regras", regras)).statusCode(201).extract().path("id");
    }
}
