package logspec.assistente;

import static logspec.assistente.LmStudioFalso.json;
import static logspec.assistente.LmStudioFalso.queda;
import static logspec.assistente.LmStudioFalso.redirecionamento;
import static logspec.assistente.LmStudioFalso.texto;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import io.smallrye.mutiny.Uni;
import io.smallrye.mutiny.subscription.Cancellable;
import java.time.Duration;
import java.util.List;
import logspec.Api;
import logspec.erros.ErroApi;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ClienteLmStudioTest {

    private static final Duration ESPERA = Duration.ofSeconds(10);
    private static final List<ClienteLmStudio.Mensagem> OI = List.of(new ClienteLmStudio.Mensagem("user", "oi"));

    private final LmStudioFalso falso = new LmStudioFalso();
    private final ClienteLmStudio cliente =
            new ClienteLmStudio(Api.JSON, Duration.ofMillis(700), Duration.ofMillis(900));

    @AfterEach
    void fechar() {
        cliente.encerrar();
        falso.close();
    }

    @Test
    void listaOsModelosQueConversam() {
        assertEquals(List.of("google/gemma-4-12b", "google/gemma-3-1b"),
                cliente.modelos(falso.endereco()).await().atMost(ESPERA));
    }

    @Test
    void conversaComOsParametrosDaEspecificacao() throws Exception {
        falso.aoConversar(texto("  Olá, ação!\n"));

        assertEquals(new ClienteLmStudio.Resposta("Olá, ação!", false), conversar().await().atMost(ESPERA));

        JsonNode corpo = Api.JSON.readTree(falso.pedido().corpo());
        assertEquals(Api.JSON.readTree("""
                {"model": "m", "temperature": 0.1, "stream": false, "max_tokens": 50, "reasoning_effort": "none",
                 "messages": [{"role": "user", "content": "oi"}]}"""), corpo);
    }

    @Test
    void comRaciocinioMandaLigado() throws Exception {
        cliente.conversarRaciocinando(falso.endereco(), "m", OI, 50).await().atMost(ESPERA);

        // O LM Studio recusa "on" em reasoning_effort: os dois campos não podem ir juntos.
        assertEquals(Api.JSON.readTree("""
                {"model": "m", "temperature": 0.1, "stream": false, "max_tokens": 50, "reasoning": "on",
                 "messages": [{"role": "user", "content": "oi"}]}"""), Api.JSON.readTree(falso.pedido().corpo()));
    }

    @Test
    void mandaOSchemaDaResposta() throws Exception {
        JsonNode schema = Api.JSON.readTree("{\"type\": \"object\"}");

        cliente.conversar(falso.endereco(), "m", OI, 50, schema).await().atMost(ESPERA);

        assertEquals(Api.JSON.readTree("""
                {"type": "json_schema", "json_schema": {"name": "resposta", "strict": true,
                 "schema": {"type": "object"}}}"""),
                Api.JSON.readTree(falso.pedido().corpo()).get("response_format"));
    }

    @Test
    void avisaQuandoARespostaFoiCortada() {
        falso.aoConversar(texto("pela meta", "length"));
        assertTrue(conversar().await().atMost(ESPERA).cortada());
    }

    @Test
    void tiraORaciocinioDaResposta() {
        falso.aoConversar(texto("<think>\nhum\n</think>\n\nÉ isto."));
        assertEquals("É isto.", conversar().await().atMost(ESPERA).texto());

        falso.aoConversar(texto("<think>\nhum, sem fim", "length"));
        assertTrue(falha(conversar(), 502).contains("raciocinando"));
    }

    @Test
    void naoSegueRedirecionamento() throws Exception {
        try (LmStudioFalso outro = new LmStudioFalso()) {
            falso.aoListar(redirecionamento(outro.endereco() + "/models"));
            assertTrue(falha(cliente.modelos(falso.endereco()), 502).contains("redirecionamento"));
            assertTrue(outro.semPedidos());
        }
    }

    @Test
    void desligadoDizOQueFazer() {
        String endereco = falso.endereco();
        falso.close();

        String mensagem = falha(cliente.modelos(endereco), 502);

        assertTrue(mensagem.contains("Sem conexão com o LM Studio em " + endereco), mensagem);
        assertTrue(mensagem.contains("inicie o servidor local"), mensagem);
    }

    @Test
    void quedaNoMeioDoPedido() {
        falso.aoConversar(queda());
        assertTrue(falha(conversar(), 502).contains("Sem conexão"));
    }

    @Test
    void oLimiteDeTempoValeComESemOsCabecalhos() throws Exception {
        falso.aoConversar(falso.silencio());
        assertTrue(falha(conversar(), 504).contains("não terminou de responder"));

        falso.aoConversar(falso.demora());
        assertTrue(falha(conversar(), 504).contains("não terminou de responder"));
        assertTrue(falso.desistiram(), "a conexão continuou aberta depois do limite");
    }

    @Test
    void cancelarFechaAConexao() throws Exception {
        falso.aoConversar(falso.demora());
        ClienteLmStudio paciente = new ClienteLmStudio(Api.JSON, ESPERA, Duration.ofMinutes(5));
        try {
            Cancellable espera = paciente.conversar(falso.endereco(), "m", OI, 50).subscribe().with(r -> { });
            falso.pedido();
            espera.cancel();
            assertTrue(falso.desistiram());
        } finally {
            paciente.encerrar();
        }
    }

    @Test
    void mostraOErroDoLmStudio() {
        falso.aoConversar(json(400, "{\"error\": {\"message\": \"context overflow\"}}"));
        assertTrue(falha(conversar(), 502).endsWith("(HTTP 400): context overflow"));

        falso.aoConversar(json(404, "{\"error\": \"" + "x".repeat(5000) + "\"}"));
        assertTrue(falha(conversar(), 502).length() < 500);

        // Endereço sem o /v1: o LM Studio responde 200 com um erro.
        assertTrue(falha(cliente.modelos(falso.endereco().replace("/v1", "")), 502).contains("Unexpected endpoint"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{\"choices\": [", "<html>oi</html>", "[]", "null", "{\"choices\": []}",
        "{\"choices\": [{\"message\": \"texto\"}]}", "{\"data\": 3}"})
    void respostaQueNaoEhDoLmStudio(String corpo) {
        falso.aoConversar(json(200, corpo)).aoListar(json(200, corpo));
        assertTrue(falha(conversar(), 502).contains("não é a do LM Studio"));
        assertTrue(falha(cliente.modelos(falso.endereco()), 502).contains("não é a do LM Studio"));
    }

    @Test
    void respostaVaziaOuGrandeDemais() {
        falso.aoConversar(texto(" \n"));
        assertTrue(falha(conversar(), 502).contains("vazia"));

        falso.aoConversar(texto("x".repeat(ClienteLmStudio.MAXIMO_DE_BYTES)));
        assertTrue(falha(conversar(), 502).contains("grande demais"));
        assertFalse(falso.semPedidos());
    }

    private Uni<ClienteLmStudio.Resposta> conversar() {
        return cliente.conversar(falso.endereco(), "m", OI, 50);
    }

    private static String falha(Uni<?> pedido, int situacao) {
        ErroApi erro = assertThrows(ErroApi.class, () -> pedido.await().atMost(ESPERA));
        assertEquals(situacao, erro.situacao(), erro.getMessage());
        return erro.getMessage();
    }
}
