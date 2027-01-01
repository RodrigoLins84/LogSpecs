package logspec.assistente;

import static io.restassured.RestAssured.given;
import static logspec.assistente.AssistenteRecursoTest.configurar;
import static logspec.assistente.LmStudioFalso.texto;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ValidatableResponse;
import jakarta.inject.Inject;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import logspec.Api;
import logspec.BancoDeTeste;
import logspec.continuo.LogDeTeste;
import logspec.continuo.Processador;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Do log contínuo à regra: as mensagens sem regra, a explicação, a sugestão e o reprocessamento. */
@QuarkusTest
@WithTestResource(BancoDeTeste.class)
class RegrasDoLogTest {

    private static final String DE = "2026-09-07T21:00:00";
    private static final String ATE = "2026-09-07T21:59:59.999999";
    private static final String H = " maquina-secreta ";
    private static final String FIXO = "{\"tipo\": \"fixo\", \"texto\": \"%s\", \"nome\": \"\", \"formato\": \"\"}";
    private static final String INTEIRO =
            "{\"tipo\": \"variavel\", \"texto\": \"\", \"nome\": \"numero\", \"formato\": \"inteiro\"}";

    @Inject
    DataSource banco;

    @Inject
    Processador processador;

    private final LmStudioFalso falso = new LmStudioFalso();

    @BeforeEach
    void preparar() {
        configurar(falso.endereco(), "gemma").statusCode(200);
    }

    @AfterEach
    void fechar() {
        falso.close();
    }

    @Test
    void daMensagemSemRegraAteALinhaReconhecida() throws Exception {
        LogDeTeste log = log(
                "Sep  7 21:00:01" + H + "app[1]: pedido 10 aceito",
                "Sep  7 21:00:02" + H + "outro: pedido 10 aceito",
                "Sep  7 21:00:03" + H + "app[2]: message repeated 3 times: [ pedido 11 aceito]",
                "Sep  7 21:00:04" + H + "app[2]: #033[31mpedido 12 aceito#033[0m",
                "Sep  7 22:30:00" + H + "app[2]: pedido 13 aceito");
        semRegra(log, DE, ATE).body("total", equalTo(2))
                .body("itens.processo", contains("app", "outro"))
                .body("itens.mensagem", contains("pedido # aceito", "pedido # aceito"))
                .body("itens.ocorrencias", contains(5, 1)).body("itens.exemploId", contains(1, 2));

        falso.aoConversar(texto("explicação"));
        Api.enviarJson("/api/assistente/explicar", Map.of("logId", log.id, "eventos", List.of(1, 3, 4)))
                .statusCode(200).body("texto", equalTo("explicação")).body("linhas", equalTo(3));
        JsonNode enviado = Api.JSON.readTree(falso.pedido().corpo());
        assertEquals("<mensagens>\napp: pedido 10 aceito\napp: pedido 11 aceito\napp: pedido 12 aceito\n</mensagens>",
                enviado.at("/messages/1/content").asText());

        falso.aoConversar(texto(resposta("pedido ", INTEIRO, " aceito")));
        JsonNode pronta = sugerir(log, List.of(1), null);
        JsonNode sugestao = pronta.get("sugestao");
        assertTrue(sugestao.get("valida").asBoolean(), pronta::toString);
        assertEquals(log.id.toString(), pronta.get("logId").asText());
        assertEquals(DE, pronta.get("de").asText());
        assertEquals(ATE, pronta.get("ate").asText());
        assertFalse(pronta.hasNonNull("analiseId"));
        assertEquals(log.conjunto, sugestao.get("conjuntoId").asText());
        assertEquals("[\"Sep  7 21:00:01" + H + "app[1]: pedido 10 aceito\"]", sugestao.get("linhas").toString());
        // As outras duas do mesmo processo. A das 22:30 está fora do período.
        assertEquals(2, sugestao.get("outrasNaoReconhecidas").asInt());
        assertEquals(0, sugestao.get("outrasReconhecidas").asInt());
        assertFalse(falso.pedido().corpo().contains("maquina-secreta"));

        salvar(log, sugestao);
        semRegra(log, DE, ATE).body("total", equalTo(2));
        reprocessar(log);
        semRegra(log, DE, ATE).body("itens.processo", contains("outro")).body("itens.exemploId", contains(2));
        given().get("/api/logs/" + log.id + "/linhas/3").then().body("evento.regra", equalTo("x"));
    }

    @Test
    void linhasDeUmGrupoSeguemAOrdemDoLogMesmoDepoisDeReprocessar() {
        LogDeTeste log = log(
                "Sep  7 21:00:00" + H + "copia[7]: Job 1 started",
                "Sep  7 21:00:01" + H + "outro[8]: no meio",
                "Sep  7 21:00:01" + H + "copia[7]:   source: /srv/a",
                "Sep  7 21:00:02" + H + "copia[7]:   target: /mnt/b",
                "Sep  7 21:00:03" + H + "copia[9]: Job 2 started",
                "Sep  7 22:30:00" + H + "copia[7]: Job 3 started");
        // Os eventos da primeira hora ganham ids maiores que o da segunda.
        reprocessar(log);
        given().get("/api/logs/" + log.id + "/linhas/3/vizinhos").then().statusCode(200)
                .body("numero", contains(1, 3, 4, 6)).body("[0].mensagem", equalTo("Job 1 started"))
                .body("[0].nomeDaRegra", nullValue());

        falso.aoConversar(texto(resposta("Job ", INTEIRO, " started")));
        JsonNode sugestao = sugerir(log, List.of(1, 3, 4), 1).get("sugestao");
        assertTrue(sugestao.get("valida").asBoolean(), sugestao::toString);
        assertEquals("grupo_copia", sugestao.at("/agrupamento/id").asText());
        assertEquals(1, sugestao.get("outrasNaoReconhecidas").asInt());

        salvar(log, sugestao);
        reprocessar(log);
        given().get("/api/logs/" + log.id + "/linhas/1").then()
                .body("evento.nomeDaRegra", equalTo("X")).body("evento.linhas.numero", contains(1, 3, 4));
        given().get("/api/logs/" + log.id + "/linhas/1/vizinhos").then()
                .body("numero", contains(1, 6)).body("[0].nomeDaRegra", equalTo("X"));
        // A tela ainda mostrava as três linhas separadas.
        pedir(corpo(log, List.of(1, 3, 4), null)).statusCode(404).body("detail", containsString("Atualize a tela"));
    }

    @Test
    void vizinhosTemLimiteDosDoisLados() {
        String[] linhas = new String[200];
        for (int i = 0; i < linhas.length; i++) {
            linhas[i] = "Sep  7 21:00:00 h p: linha " + (i + 1);
        }
        given().get("/api/logs/" + log(linhas).id + "/linhas/51/vizinhos").then().body("", hasSize(110))
                .body("[0].numero", equalTo(41)).body("[10].numero", equalTo(51)).body("[109].numero", equalTo(150));
    }

    @Test
    void recusaPedidoRuimSemChamarOModelo() {
        LogDeTeste log = log("Sep  7 21:00:00 h p: a");
        log.enviar("Sep  7 21:00:01 h p: pendente");
        LogDeTeste outro = log("Sep  7 21:00:00 h p: b");

        Map<String, Object> dois = corpo(log, List.of(1), null);
        dois.put("analiseId", UUID.randomUUID());
        pedir(dois).statusCode(400).body("detail", containsString("só um deles"));
        Api.enviarJson("/api/assistente/explicar", dois).statusCode(400);
        pedir(Map.of("logId", log.id, "eventos", List.of(1))).statusCode(400).body("campo", equalTo("de"));
        pedir(Map.of("analiseId", UUID.randomUUID(), "de", DE, "ate", ATE, "eventos", List.of(1))).statusCode(400);
        Map<String, Object> inexistente = corpo(log, List.of(1), null);
        inexistente.put("logId", UUID.randomUUID());
        pedir(inexistente).statusCode(404).body("detail", equalTo("Log não encontrado"));
        // Sem evento, e de outro log.
        pedir(corpo(log, List.of(1, 2), null)).statusCode(404);
        pedir(corpo(outro, List.of(2), null)).statusCode(404);
        Api.enviarJson("/api/assistente/explicar", Map.of("logId", outro.id, "eventos", List.of(2))).statusCode(404);
        given().get("/api/logs/" + log.id + "/linhas/2/vizinhos").then().statusCode(404);
        semRegra(log, ATE, DE, 400).body("campo", equalTo("ate"));
        given().queryParam("de", DE).queryParam("ate", ATE).get("/api/logs/" + UUID.randomUUID() + "/sem-regra")
                .then().statusCode(404);
        assertTrue(falso.semPedidos());
    }

    private LogDeTeste log(String... linhas) {
        LogDeTeste log = new LogDeTeste(banco);
        log.enviar(linhas);
        log.fechar(processador);
        return log;
    }

    private void reprocessar(LogDeTeste log) {
        Api.enviarJson("/api/logs/" + log.id + "/reprocessamento", Map.of("de", DE, "ate", ATE)).statusCode(202);
        log.fechar(processador);
    }

    private static void salvar(LogDeTeste log, JsonNode sugestao) {
        ObjectNode regras = log.regras.deepCopy();
        regras.withArray("regras").add(sugestao.get("regra"));
        if (sugestao.hasNonNull("agrupamento")) {
            regras.withArray("agrupamentos").add(sugestao.get("agrupamento"));
        }
        Api.enviarJson("/api/conjuntos/" + log.conjunto + "/versoes", Map.of("versaoBase", 1, "regras", regras))
                .statusCode(201);
    }

    private static ValidatableResponse semRegra(LogDeTeste log, String de, String ate) {
        return semRegra(log, de, ate, 200);
    }

    private static ValidatableResponse semRegra(LogDeTeste log, String de, String ate, int codigo) {
        return given().queryParam("de", de).queryParam("ate", ate).get("/api/logs/" + log.id + "/sem-regra").then()
                .statusCode(codigo);
    }

    private static String resposta(String inicio, String variavel, String fim) {
        return "{\"explicacao\": \"\", \"id\": \"x\", \"nome\": \"X\", \"categoria\": \"X\", \"severidade\": \"INFO\","
                + " \"partes\": [" + FIXO.formatted(inicio) + "," + variavel + "," + FIXO.formatted(fim) + "]}";
    }

    private static JsonNode sugerir(LogDeTeste log, List<Integer> linhas, Integer primeira) {
        return SugerirRegraTest.esperar(
                pedir(corpo(log, linhas, primeira)).statusCode(202).extract().path("id"));
    }

    private static Map<String, Object> corpo(LogDeTeste log, List<Integer> linhas, Integer primeira) {
        Map<String, Object> corpo = new HashMap<>(Map.of("logId", log.id, "de", DE, "ate", ATE, "eventos", linhas));
        if (primeira != null) {
            corpo.put("primeira", primeira);
        }
        return corpo;
    }

    private static ValidatableResponse pedir(Map<String, Object> corpo) {
        return Api.enviarJson("/api/assistente/sugestoes", corpo);
    }
}
