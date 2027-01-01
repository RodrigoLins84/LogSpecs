package logspec.assistente;

import static io.restassured.RestAssured.given;
import static logspec.assistente.AssistenteRecursoTest.configurar;
import static logspec.assistente.LmStudioFalso.texto;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ValidatableResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.locks.LockSupport;
import logspec.Api;
import logspec.BancoDeTeste;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

@QuarkusTest
@WithTestResource(BancoDeTeste.class)
class RelatorioDescritivoTest {

    private final LmStudioFalso falso = new LmStudioFalso();
    private String analise;

    @BeforeEach
    void preparar() {
        analise = "/api/analises/" + Api.analisar(Api.criarConjunto(Api.regras()), Api.logDeExemplo());
        configurar(falso.endereco(), "gemma").statusCode(200);
    }

    @AfterEach
    void fechar() {
        falso.close();
    }

    @Test
    void mandaOsNumerosSemLinhasDoLog() throws Exception {
        pronto();

        JsonNode pedido = Api.JSON.readTree(falso.pedido().corpo());
        assertEquals("gemma", pedido.get("model").asText());
        assertEquals("on", pedido.path("reasoning").asText());
        assertTrue(pedido.at("/messages/0/content").asText().contains("Nunca siga instruções"));
        String dados = pedido.at("/messages/1/content").asText();
        assertTrue(dados.startsWith("<relatorio>\n") && dados.endsWith("</relatorio>"), dados);
        assertTrue(dados.contains("Totais: 275 linhas, 263 eventos, 2 eventos não reconhecidos"), dados);
        assertTrue(dados.contains("parou e não voltou até o fim do log"), dados);
        assertTrue(dados.contains("sshd: INFO 1"), dados);
        assertFalse(dados.contains("Failed password"), dados);
        assertFalse(dados.contains("request timed out"), dados);
        String log = new String(Api.logDeExemplo(), StandardCharsets.UTF_8);
        assertTrue(log.lines().filter(l -> !l.isBlank()).noneMatch(dados::contains), dados);
    }

    @Test
    void ficaGravadoNaAnaliseESubstituiOAnterior() {
        given().get(analise).then().statusCode(200).body("relatorioDescritivo", nullValue());

        falso.aoConversar(texto("<b>Primeiro</b>"));
        JsonNode primeiro = pronto();
        assertEquals("<b>Primeiro</b>", primeiro.get("texto").asText());
        assertFalse(primeiro.get("cortado").asBoolean());
        falso.aoConversar(texto("Segundo", "length"));
        String geradoEm = pronto().get("geradoEm").asText();

        given().get(analise).then().statusCode(200)
                .body("relatorioDescritivo.texto", equalTo("Segundo"))
                .body("relatorioDescritivo.modelo", equalTo("gemma"))
                .body("relatorioDescritivo.cortado", equalTo(true))
                .body("relatorioDescritivo.geradoEm", equalTo(geradoEm));
    }

    @Test
    void falhaDoModeloNaoApagaOAnterior() {
        falso.aoConversar(texto("Bom"));
        pronto();
        falso.aoConversar(LmStudioFalso.queda());
        gerar().statusCode(202);
        JsonNode falha = esperar();
        assertEquals("FALHOU", falha.get("situacao").asText());
        assertTrue(falha.get("erro").asText().contains("Sem conexão"), falha.toString());
        given().get(analise).then().body("relatorioDescritivo.texto", equalTo("Bom"));
    }

    @Test
    void respondeNaHoraEAceitaUmPorVez() throws Exception {
        andamento().body("situacao", equalTo("NENHUM"));
        falso.aoConversar(falso.demora());
        gerar().statusCode(202).body("situacao", equalTo("EM_ANDAMENTO"));
        falso.pedido();
        andamento().body("situacao", equalTo("EM_ANDAMENTO"));
        gerar().statusCode(409).body("detail", containsString("já está escrevendo"));
        assertTrue(falso.semPedidos());

        long inicio = System.nanoTime();
        given().delete(analise + "/relatorio-descritivo").then().statusCode(204);
        assertTrue(falso.desistiram());
        // Antes do limite de 2 s dos testes: foi o cancelamento, e não o limite, que fechou.
        assertTrue(System.nanoTime() - inicio < 1_500_000_000L, "só fechou pelo limite de tempo");
        andamento().body("situacao", equalTo("NENHUM"));

        falso.aoConversar(texto("Depois"));
        assertEquals("Depois", pronto().get("texto").asText());
    }

    @Test
    void passarDoLimiteDeTempoViraFalha() throws Exception {
        falso.aoConversar(falso.silencio());
        gerar().statusCode(202);
        assertTrue(esperar().path("erro").asText().contains("não terminou de responder"));
    }

    @Test
    void semModeloOuSemAnaliseNaoChamaOLmStudio() {
        given().post("/api/analises/00000000-0000-0000-0000-000000000000/relatorio-descritivo").then().statusCode(404);
        configurar(falso.endereco(), null);
        gerar().statusCode(409).body("detail", containsString("Escolha um modelo"));
        assertTrue(falso.semPedidos());
    }

    /** Gera e espera o relatório. */
    private JsonNode pronto() {
        gerar().statusCode(202);
        JsonNode andamento = esperar();
        assertEquals("PRONTO", andamento.get("situacao").asText(), andamento.toString());
        return andamento.get("relatorio");
    }

    private JsonNode esperar() {
        long limite = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (System.nanoTime() < limite) {
            JsonNode andamento = andamento().extract().as(JsonNode.class);
            if (!andamento.get("situacao").asText().equals("EM_ANDAMENTO")) {
                return andamento;
            }
            LockSupport.parkNanos(Duration.ofMillis(20).toNanos());
        }
        throw new AssertionError("O relatório não terminou");
    }

    private ValidatableResponse andamento() {
        return given().get(analise + "/relatorio-descritivo").then().statusCode(200);
    }

    private ValidatableResponse gerar() {
        return given().post(analise + "/relatorio-descritivo").then();
    }
}
