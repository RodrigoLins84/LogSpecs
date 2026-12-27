package logspec.assistente;

import static io.restassured.RestAssured.given;
import static logspec.assistente.AssistenteRecursoTest.configurar;
import static logspec.assistente.LmStudioFalso.texto;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ValidatableResponse;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import logspec.Api;
import logspec.BancoDeTeste;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Linhas que o usuário diz serem do mesmo grupo: o servidor monta o agrupamento, e o modelo só faz a regra. */
@QuarkusTest
@WithTestResource(BancoDeTeste.class)
class SugerirGrupoTest {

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
    void rascunhoComOComecoDeCadaLinhaJuntaTudoEmUmEvento() throws Exception {
        List<String> log = List.of(
                "Sep  7 21:40:00 h copia[7]: Job 1 started",
                "Sep  7 21:40:01 h outro[8]: no meio",
                "Sep  7 21:40:01 h copia[7]:   source: /srv/a",
                "Sep  7 21:40:05 h copia[7]: 48 files",
                "Sep  7 21:40:05 h copia[7]:   source: /srv/b",
                "Sep  7 21:40:06 h copia[9]: Job 2 started");
        String analise = analisar(log);
        List<Integer> vizinhos = vizinhos(analise, "Job 1");
        assertEquals(4, vizinhos.size());
        falso.aoConversar(texto(regra("Job ", "numero", " started")));

        JsonNode sugestao = sugerir(analise, vizinhos, vizinhos.getFirst());

        assertTrue(sugestao.get("valida").asBoolean(), sugestao::toString);
        assertEquals(Api.JSON.readTree("""
                {"id": "grupo_copia", "processos": ["copia"], "modo": "continuacao", "maxLinhas": 500,
                 "intervaloMaxSegundos": 4, "continuacao": [
                 {"casar": "inicio", "padrao": [{"tipo": "espaco"}, {"tipo": "fixo", "texto": "source:"}]},
                 {"casar": "inicio", "padrao": [{"tipo": "variavel", "nome": "numero", "formato": "inteiro"}]}]}"""),
                sugestao.get("agrupamento"));
        assertEquals("{\"agrupamento\":\"grupo_copia\"}", sugestao.at("/regra/quando").toString());
        // A primeira linha do outro grupo é um evento avulso na análise.
        assertEquals(1, sugestao.get("outrasNaoReconhecidas").asInt());
        String enviado = falso.pedido().corpo();
        assertTrue(enviado.contains("Job 1 started"));
        assertFalse(enviado.contains("source:"), "o modelo só recebe a primeira linha");

        // Salvas juntas, as duas juntam as linhas de verdade.
        ObjectNode regras = Api.regras();
        regras.withArray("agrupamentos").add(sugestao.get("agrupamento"));
        regras.withArray("regras").add(sugestao.get("regra"));
        String depois = Api.analisar(Api.criarConjunto(regras), juntar(log));
        given().get("/api/analises/" + depois + "/eventos?regra=x").then()
                .body("itens.quantidadeLinhas", equalTo(List.of(4)));
    }

    @Test
    void stackTraceParteDoModeloPronto() {
        String analise = analisar(List.of(
                "Sep  7 21:40:00 h app[7]: Falha 12 no pedido",
                "Sep  7 21:40:00 h app[7]: java.lang.IllegalStateException: x",
                "Sep  7 21:40:00 h app[7]: \tat a.B.c(B.java:1)",
                "Sep  7 21:40:00 h app[7]: Caused by: java.io.IOException: y",
                "Sep  7 21:40:00 h app[7]: \t... 3 more"));
        List<Integer> todos = vizinhos(analise, "Falha");
        falso.aoConversar(texto(regra("Falha ", "numero", " no pedido")));

        JsonNode sugestao = sugerir(analise, todos, todos.getFirst());
        assertTrue(sugestao.get("valida").asBoolean(), sugestao::toString);
        // O conjunto já tem um "stack_trace_java", para outro processo.
        assertEquals("stack_trace_java_2", sugestao.at("/agrupamento/id").asText());
        assertEquals("[\"app\"]", sugestao.at("/agrupamento/processos").toString());
        assertEquals(4, sugestao.at("/agrupamento/continuacao").size());

        // Quando a exceção abre o grupo, ela não pode ser também uma continuação.
        falso.aoConversar(texto(regra("java.lang.IllegalStateException: x", null, null)));
        JsonNode daExcecao = sugerir(analise, todos.subList(1, 5), todos.get(1));
        assertTrue(daExcecao.get("valida").asBoolean(), daExcecao::toString);
        assertEquals(3, daExcecao.at("/agrupamento/continuacao").size());
    }

    @Test
    void falhaDoKernelParteDoModeloPronto() {
        ObjectNode regras = Api.regras();
        regras.withArray("agrupamentos").remove(1);
        for (int i = regras.withArray("regras").size() - 1; i >= 0; i--) {
            if (regras.at("/regras/" + i + "/quando/agrupamento").asText().equals("falha_kernel")) {
                regras.withArray("regras").remove(i);
            }
        }
        String analise = Api.analisar(Api.criarConjunto(regras), juntar(List.of(
                "Sep  7 21:40:00 h kernel: [ 1.0] WARNING: CPU: 1 PID: 2",
                "Sep  7 21:40:00 h kernel: [ 1.0] Call trace:",
                "Sep  7 21:40:00 h kernel: [ 1.0] ---[ end trace 0 ]---")));
        List<Integer> todos = vizinhos(analise, "WARNING");
        falso.aoConversar(texto(regra("WARNING: CPU: ", "cpu", " PID: 2")));

        JsonNode sugestao = sugerir(analise, todos, todos.getFirst());

        assertTrue(sugestao.get("valida").asBoolean(), sugestao::toString);
        assertEquals("falha_kernel", sugestao.at("/agrupamento/id").asText());
        assertEquals("inicio_fim", sugestao.at("/agrupamento/modo").asText());
    }

    @Test
    void grupoQueNaoFuncionaNuncaApareceComoValido() {
        // As duas linhas começam igual: a que abre o grupo também continuaria o anterior.
        String analise = analisar(List.of("Sep  7 21:40:00 h p[7]: passo a", "Sep  7 21:40:00 h p[7]: passo a"));
        List<Integer> todos = vizinhos(analise, "passo");
        falso.aoConversar(texto(regra("passo a", null, null)));

        JsonNode sugestao = sugerir(analise, todos, todos.getFirst());

        assertFalse(sugestao.get("valida").asBoolean());
        assertTrue(sugestao.at("/erros/0").asText().contains("também casa com um trecho de continuação"),
                sugestao::toString);
    }

    @Test
    void recusaGrupoDeUmaLinhaDeOutraOrigemOuForaDeOrdem() {
        String analise = analisar(List.of("Sep  7 21:40:00 h p[7]: a", "Sep  7 21:40:00 h p[7]: b",
                "Sep  7 21:40:00 h p[8]: c"));
        List<Integer> ids = given().get("/api/analises/" + analise + "/eventos").then().extract().path("itens.id");
        pedir(analise, ids.subList(0, 1), ids.get(0)).statusCode(400).body("detail", containsString("de 2 a 100"));
        pedir(analise, ids.subList(0, 2), ids.get(1)).statusCode(400).body("detail", containsString("antes"));
        pedir(analise, ids, ids.get(0)).statusCode(400).body("detail", containsString("mesmo host, processo e PID"));
        given().get("/api/analises/" + analise + "/eventos/-1/vizinhos").then().statusCode(404);
        assertTrue(falso.semPedidos());
    }

    @Test
    void vizinhosTemLimiteDosDoisLados() {
        String analise = analisar(IntStream.range(0, 200)
                .mapToObj(i -> "Sep  7 21:40:00 h p: linha " + (i == 50 ? "alvo" : "n" + i)).toList());
        List<String> mensagens = given().get("/api/analises/" + analise + "/eventos/"
                + evento(analise, "alvo") + "/vizinhos").then().statusCode(200).extract().path("mensagem");
        assertEquals(110, mensagens.size());
        assertEquals("linha n40", mensagens.getFirst());
        assertEquals("linha alvo", mensagens.get(10));
        assertEquals("linha n149", mensagens.getLast());
    }

    private static String regra(String inicio, String variavel, String fim) {
        String fixo = "{\"tipo\": \"fixo\", \"texto\": \"%s\", \"nome\": \"\", \"formato\": \"\"}";
        return "{\"explicacao\": \"\", \"id\": \"x\", \"nome\": \"X\", \"categoria\": \"X\", \"severidade\": \"INFO\","
                + " \"partes\": [" + fixo.formatted(inicio) + (variavel == null ? "" : ", {\"tipo\": \"variavel\","
                + " \"texto\": \"\", \"nome\": \"" + variavel + "\", \"formato\": \"inteiro\"}, "
                + fixo.formatted(fim)) + "]}";
    }

    private static byte[] juntar(List<String> log) {
        return (String.join("\n", log) + "\n").getBytes(StandardCharsets.UTF_8);
    }

    private static String analisar(List<String> log) {
        return Api.analisar(Api.criarConjunto(Api.regras()), juntar(log));
    }

    private static int evento(String analise, String texto) {
        return given().queryParam("texto", texto).get("/api/analises/" + analise + "/eventos").then().statusCode(200)
                .extract().path("itens[0].id");
    }

    private static List<Integer> vizinhos(String analise, String texto) {
        return given().get("/api/analises/" + analise + "/eventos/" + evento(analise, texto) + "/vizinhos").then()
                .statusCode(200).extract().path("id");
    }

    private static JsonNode sugerir(String analise, List<Integer> eventos, int primeira) {
        String id = pedir(analise, eventos, primeira).statusCode(202).extract().path("id");
        return SugerirRegraTest.esperar(id).get("sugestao");
    }

    private static ValidatableResponse pedir(String analise, List<Integer> eventos, int primeira) {
        Map<String, Object> corpo = new HashMap<>(Map.of("analiseId", analise, "eventos", eventos));
        corpo.put("primeira", primeira);
        return Api.enviarJson("/api/assistente/sugestoes", corpo);
    }
}
