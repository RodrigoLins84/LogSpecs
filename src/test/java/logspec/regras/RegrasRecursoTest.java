package logspec.regras;

import static logspec.Api.analisar;
import static logspec.Api.criarConjunto;
import static logspec.Api.enviarJson;
import static logspec.Api.logDeExemplo;
import static logspec.Api.regras;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.path.json.JsonPath;
import io.restassured.response.ValidatableResponse;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import logspec.BancoDeTeste;
import org.junit.jupiter.api.Test;

@QuarkusTest
@WithTestResource(BancoDeTeste.class)
class RegrasRecursoTest {

    @Test
    void validaSemSalvar() {
        ObjectNode regras = regras();
        enviarJson("/api/regras/validar", regras.toString()).statusCode(200)
                .body("valido", equalTo(true)).body("problemas", hasSize(0));

        ((ObjectNode) regras.at("/heartbeats/0")).put("regra", "nao_existe");
        enviarJson("/api/regras/validar", regras.toString()).statusCode(200)
                .body("valido", equalTo(false)).body("problemas.caminho", hasItem("heartbeats[0].regra"))
                .body("problemas[0].aviso", equalTo(false));
        for (String malformado : List.of("{", "", "{\"nome\":\"a\",\"nome\":\"b\"}")) {
            enviarJson("/api/regras/validar", malformado).statusCode(200)
                    .body("valido", equalTo(false)).body("problemas[0].codigo", equalTo("JSON_INVALIDO"));
        }
    }

    @Test
    void destaqueFicaNoLugarCertoComAcentosECoresAnsi() {
        String gpio = "Sep  7 21:40:01 máquina standalone.sh[1]: \u001B[0m#033[32m21:40:01,123 INFO  [br.Gpio] (ação) "
                + "lendo 48 para pino 13\u001B[m";

        JsonPath teste = testar(List.of(gpio));

        assertEquals("gpio_leitura", teste.getString("eventos[0].regra"));
        assertEquals(Map.of("valor", "48", "pino", "13"), teste.getMap("eventos[0].campos"));
        assertEquals(Map.of("valor", "48", "pino", "13"), destacados(teste, 0));
    }

    @Test
    void destacaEmGruposEEmMensagensRepetidas() {
        String[] exemplo = new String(logDeExemplo(), StandardCharsets.UTF_8).split("\n");
        // O stack trace, com a linha do CRON no meio.
        JsonPath grupo = testar(List.of(exemplo).subList(105, 113));

        assertEquals(List.of(1, 2, 3, 5, 6, 7, 8), grupo.getList("eventos[0].linhas"));
        assertEquals("excecao_java", grupo.getString("eventos[0].regra"));
        assertEquals(grupo.getMap("eventos[0].campos"), destacados(grupo, 0));

        JsonPath repetida = testar(List.of("Sep  7 10:00:00 h kernel: message repeated 3 times: "
                + "[ eth0: link down, transmission failed after 3 retries]"));
        assertEquals("link_caiu", repetida.getString("eventos[0].regra"));
        assertEquals(repetida.getMap("eventos[0].campos"), destacados(repetida, 0));
    }

    @Test
    void dizSeARegraEmTesteCasaMasOutraVenceu() {
        String linha = "Sep  7 21:40:01 h standalone.sh[1]: \u001B[32m21:40:01,123 INFO  [br.Gpio] (ação) "
                + "lendo 48 para pino 13";
        ObjectNode regras = regras();
        ObjectNode nova = regras.withArray("regras").addObject();
        nova.put("id", "nova").put("nome", "Nova").put("categoria", "X").put("severidade", "INFO")
                .put("prioridade", "baixa").put("casar", "inicio");
        nova.withArray("padrao").addObject().put("tipo", "fixo").put("texto", "lendo ");
        nova.withArray("padrao").addObject().put("tipo", "variavel").put("nome", "lido").put("formato", "inteiro");
        for (boolean ativa : List.of(true, false)) {
            nova.put("ativa", ativa);
            JsonPath teste = enviarJson("/api/regras/testar",
                    Map.of("regras", regras, "linhas", List.of(linha), "regra", "nova")).statusCode(200)
                    .body("eventos[0].regra", equalTo("gpio_leitura")).extract().jsonPath();
            assertEquals(Map.of("lido", "48"), teste.getMap("eventos[0].regraTestada.campos"));
            assertEquals("48", teste.getString("linhas[0].texto").substring(
                    teste.getInt("eventos[0].regraTestada.destaques[0].inicio"),
                    teste.getInt("eventos[0].regraTestada.destaques[0].fim")));
        }
        // A que venceu, a que não casa e a que não existe.
        for (String regra : List.of("gpio_leitura", "link_caiu")) {
            enviarJson("/api/regras/testar", Map.of("regras", regras, "linhas", List.of(linha), "regra", regra))
                    .statusCode(200).body("eventos[0].regraTestada", nullValue());
        }
        enviarJson("/api/regras/testar", Map.of("regras", regras, "linhas", List.of(linha), "regra", "nao_existe"))
                .statusCode(400).body("detail", containsString("nao_existe"));
    }

    @Test
    void nenhumaLinhaSomeDoTeste() {
        enviarJson("/api/regras/testar", Map.of("regras", regras(), "dataReferencia", "2026-09-08",
                "linhas", List.of("sem cabeçalho", "", "Sep  7 10:00:00 h outro: a"))).statusCode(200)
                .body("linhasSemCabecalho", equalTo(1)).body("linhas.numero", equalTo(List.of(1, 3)))
                .body("eventos", hasSize(1)).body("eventos[0].categoria", equalTo("NAO_RECONHECIDO"))
                .body("eventos[0].regra", nullValue()).body("eventos[0].linhas", equalTo(List.of(3)));
        enviarJson("/api/regras/testar", Map.of("regras", regras(), "linhas", List.of())).statusCode(200)
                .body("eventos", hasSize(0));
    }

    @Test
    void testeRecusaRegrasComErroELinhasDemais() {
        ObjectNode ruins = regras();
        ruins.remove("versao");
        enviarJson("/api/regras/testar", Map.of("regras", ruins, "linhas", List.of("a"))).statusCode(400)
                .body("erros.caminho", hasItem("versao"));
        enviarJson("/api/regras/testar", Map.of("regras", regras(), "linhas", Collections.nCopies(501, "a")))
                .statusCode(400).body("detail", containsString("500"));
        enviarJson("/api/regras/testar", Map.of("regras", regras(), "linhas", List.of("a\nb"))).statusCode(400);
        enviarJson("/api/regras/testar", Map.of("linhas", List.of("a"))).statusCode(400);
        enviarJson("/api/regras/testar", "{\"regras\":{},\"linhas\":[null]}").statusCode(400);
    }

    @Test
    void sugereOIntervaloMedidoNaAnalise() {
        String analise = analisar(criarConjunto(regras()), logDeExemplo());

        sugerir(analise, "gpio_leitura", List.of("pino")).statusCode(200)
                .body("intervaloSegundos", equalTo(11.0f)).body("toleranciaSegundos", equalTo(5.5f))
                .body("ocorrencias", equalTo(134)).body("series", equalTo(1))
                .body("distancias", equalTo(133)).body("acimaDoLimite", equalTo(0));
        sugerir(analise, "gpio_leitura", List.of("nao_existe")).statusCode(422)
                .body("detail", containsString("nao_existe"));
        sugerir(analise, "nao_existe", List.of()).statusCode(422);
        sugerir(analise, "excecao_java", List.of()).statusCode(422).body("detail", containsString("repetições"));
        sugerir(UUID.randomUUID().toString(), "gpio_leitura", List.of()).statusCode(404);
        enviarJson("/api/regras/sugerir-heartbeat", Map.of("regra", "a")).statusCode(400);
    }

    private static ValidatableResponse sugerir(
            String analise, String regra, List<String> chave) {
        return enviarJson("/api/regras/sugerir-heartbeat",
                Map.of("analiseId", analise, "regra", regra, "chave", chave));
    }

    private static JsonPath testar(List<String> linhas) {
        return enviarJson("/api/regras/testar",
                Map.of("regras", regras(), "linhas", linhas, "dataReferencia", "2026-09-08"))
                .statusCode(200).extract().jsonPath();
    }

    /** Recorta cada destaque do texto devolvido, como a interface fará. Em campo repetido vale o último. */
    private static Map<String, String> destacados(JsonPath teste, int evento) {
        Map<String, String> valores = new HashMap<>();
        for (Map<String, Object> d : teste.<Map<String, Object>>getList("eventos[" + evento + "].destaques")) {
            String texto = teste.getString("linhas.find { it.numero == " + d.get("linha") + " }.texto");
            valores.put((String) d.get("campo"), texto.substring((int) d.get("inicio"), (int) d.get("fim")));
        }
        return valores;
    }
}
