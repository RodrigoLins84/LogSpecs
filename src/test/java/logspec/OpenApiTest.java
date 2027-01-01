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
import java.util.List;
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
        String documento = documento();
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
                "GET /api/analises/{id}/eventos/{eventoId}/vizinhos",
                "GET /api/analises/{id}/linhas",
                "GET /api/analises/{id}/nao-reconhecidos",
                "GET /api/analises/{id}/comparacao",
                "GET /api/analises/{id}/relatorio",
                "GET /api/analises/{id}/heartbeats",
                "POST /api/analises/{id}/relatorio-descritivo",
                "GET /api/analises/{id}/relatorio-descritivo",
                "DELETE /api/analises/{id}/relatorio-descritivo",
                "GET /api/logs",
                "GET /api/logs/resumo",
                "GET /api/logs/{id}",
                "GET /api/logs/{id}/contagem",
                "GET /api/logs/{id}/contagem-por-severidade",
                "GET /api/logs/{id}/linhas",
                "GET /api/logs/{id}/linhas/{numero}",
                "GET /api/logs/{id}/linhas/{numero}/vizinhos",
                "GET /api/logs/{id}/sem-regra",
                "POST /api/logs",
                "PUT /api/logs/{id}",
                "DELETE /api/logs/{id}",
                "POST /api/logs/{id}/chave",
                "POST /api/logs/{id}/reprocessamento",
                "POST /api/logs/{id}/analises",
                "POST /api/recepcao/paginas",
                "GET /api/recepcao/marcador",
                "GET /api/tipos-de-log",
                "POST /api/tipos-de-log",
                "PUT /api/tipos-de-log/{id}",
                "DELETE /api/tipos-de-log/{id}",
                "GET /api/assistente/configuracao",
                "PUT /api/assistente/configuracao",
                "GET /api/assistente/modelos",
                "POST /api/assistente/explicar",
                "POST /api/assistente/sugestoes",
                "GET /api/assistente/sugestoes/{id}",
                "DELETE /api/assistente/sugestoes/{id}")), descritos);
    }

    /** O cliente é gerado sem subir o backend, a partir da cópia em contracts/. */
    @Test
    void copiaEmContractsEstaAtualizada() throws Exception {
        Path gerado = Path.of("target/openapi.json");
        Files.writeString(gerado, documento());

        assertEquals(Files.readString(Path.of("contracts/openapi.json")), Files.readString(gerado),
                "Se a mudança na API foi intencional: cp target/openapi.json contracts/openapi.json");
    }

    @Test
    void camposQuePodemFaltarExistem() throws Exception {
        JsonNode schemas = Api.JSON.readTree(documento()).at("/components/schemas");
        CamposObrigatorios.PODEM_FALTAR.forEach((nome, campos) -> campos.forEach(
                campo -> assertTrue(schemas.path(nome).path("properties").has(campo), nome + "." + campo)));
    }

    /** Um campo marcado como obrigatório que faltasse quebraria a interface sem aviso do compilador. */
    @Test
    void respostasTrazemOsCamposObrigatorios() throws Exception {
        JsonNode documento = Api.JSON.readTree(documento());
        String versao = Api.criarConjunto(Api.regras());
        String analise = "/api/analises/" + Api.analisar(versao, Api.logDeExemplo());
        int evento = given().get(analise + "/eventos?naoReconhecidos=true").then().extract().path("itens[0].id");
        JsonNode criado = Api.JSON.readTree(Api.enviarJson("/api/logs", Map.of("nome", "syslog", "maquina", "orangepi",
                "caminho", "/var/log/syslog", "tipoId", Api.criarTipoDeLog())).statusCode(201).extract().asString());
        given().header("Authorization", "Bearer " + criado.get("chave").asText()).contentType("application/json")
                .body(Api.JSON.valueToTree(Map.of("dataReferencia", "2026-09-07T21:00:00", "arquivo", "9f".repeat(32),
                        "posicao", 1, "linhas", List.of("Sep  7 21:00:00 h app: um"))).toString())
                .post("/api/recepcao/paginas").then().statusCode(200);
        String log = "/api/logs/" + criado.at("/log/id").asText();
        String periodo = "?de=2026-09-07T00:00:00&ate=2026-09-07T23:59:59";
        String vazia = "/api/analises/" + Api.analisar(versao, new byte[0]);

        for (String endereco : List.of("/api/analises", "/api/conjuntos", "/api/tipos-de-log", "/api/logs",
                "/api/logs/resumo", log, log + "/contagem" + periodo, log + "/linhas" + periodo, log + "/linhas/1",
                "/api/assistente/configuracao", analise, analise + "/eventos",
                analise + "/eventos/" + evento, analise + "/eventos/" + evento + "/vizinhos", analise + "/linhas", analise + "/nao-reconhecidos",
                analise + "/relatorio", analise + "/relatorio-descritivo",
                analise + "/heartbeats", vazia,
                vazia + "/relatorio", vazia + "/heartbeats", "/api/analises/nao-e-uuid")) {
            String modelo = endereco.replaceAll("\\?.*", "").replaceAll("[0-9a-f-]{36}", "{id}")
                    .replaceAll("linhas/\\d+", "linhas/{numero}").replaceAll("eventos/\\d+", "eventos/{eventoId}");
            JsonNode schema = endereco.endsWith("nao-e-uuid")
                    ? documento.at("/components/schemas/ProblemaHttp")
                    : documento.path("paths").path(modelo).at("/get/responses/200/content/application~1json/schema");
            assertTrue(!schema.isMissingNode(), modelo);
            conferir(documento, schema, Api.JSON.readTree(given().get(endereco).asString()), endereco);
        }
    }

    private static void conferir(JsonNode documento, JsonNode schema, JsonNode valor, String onde) {
        if (schema.has("$ref")) {
            conferir(documento, documento.at(schema.get("$ref").asText().substring(1)), valor, onde);
            return;
        }
        schema.path("required").forEach(campo -> assertTrue(valor.has(campo.asText()), onde + "." + campo.asText()));
        for (Map.Entry<String, JsonNode> campo : schema.path("properties").properties()) {
            if (valor.has(campo.getKey())) {
                conferir(documento, campo.getValue(), valor.get(campo.getKey()), onde + "." + campo.getKey());
            }
        }
        if (schema.has("items")) {
            valor.forEach(item -> conferir(documento, schema.get("items"), item, onde + "[]"));
        }
    }

    private static String documento() {
        return given().queryParam("format", "json").get("/q/openapi").then().statusCode(200).extract().asString();
    }
}
