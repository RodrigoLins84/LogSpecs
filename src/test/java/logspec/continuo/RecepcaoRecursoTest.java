package logspec.continuo;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.response.ValidatableResponse;
import jakarta.inject.Inject;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;
import javax.sql.DataSource;
import logspec.Api;
import logspec.BancoDeTeste;
import org.junit.jupiter.api.Test;

@QuarkusTest
@WithTestResource(BancoDeTeste.class)
class RecepcaoRecursoTest {

    private static final String PAGINAS = "/api/recepcao/paginas";
    private static final String MARCADOR = "/api/recepcao/marcador";
    private static final String ARQUIVO = "9f".repeat(32);
    private static final String INICIO = "2026-09-07T21:40:01";
    private static final String LINHA = "Sep  7 21:40:01 orangepi app: a";

    @Inject
    DataSource banco;

    private record Log(String id, String chave) {
    }

    @Test
    void gravaEDevolveOMarcador() throws SQLException {
        Log log = criarLog();
        marcador(log.chave()).statusCode(200).body("marcador", nullValue());

        enviar(log.chave(), primeira(100, LINHA, "Sep  7 21:40:05 orangepi app: b", "continua")).statusCode(200)
                .body("marcador.arquivo", equalTo(ARQUIVO)).body("marcador.posicao", equalTo(100))
                .body("marcador.dataUltimaLinha", equalTo("2026-09-07T21:40:05"));

        marcador(log.chave()).statusCode(200).body("marcador.posicao", equalTo(100));
        assertEquals(List.of(
                "1|2026-09-07 21:40:01|NAO_PROCESSADA|" + LINHA,
                "2|2026-09-07 21:40:05|NAO_PROCESSADA|Sep  7 21:40:05 orangepi app: b",
                "3|2026-09-07 21:40:05|NAO_PROCESSADA|continua"), linhas(log));
        given().get("/api/logs").then().statusCode(200)
                .body("find { it.id == '" + log.id() + "' }.ultimoRecebimento", org.hamcrest.Matchers.notNullValue());
    }

    @Test
    void milLinhasSimMilEUmaNao() throws SQLException {
        Log log = criarLog();
        enviar(log.chave(), primeira(9, Collections.nCopies(1001, LINHA).toArray(String[]::new))).statusCode(400)
                .contentType("application/problem+json").body("campo", equalTo("linhas"));
        assertEquals(List.of(), linhas(log));
        marcador(log.chave()).body("marcador", nullValue());

        enviar(log.chave(), primeira(9, Collections.nCopies(1000, LINHA).toArray(String[]::new))).statusCode(200);
        assertEquals(1000, linhas(log).size());
    }

    @Test
    void aMesmaPaginaDuasVezesEhGravadaUmaVez() throws SQLException {
        Log log = criarLog();
        Map<String, Object> primeira = primeira(100, LINHA);
        Map<String, Object> marcador = enviar(log.chave(), primeira).statusCode(200).extract().path("marcador");
        enviar(log.chave(), primeira).statusCode(409).contentType("application/problem+json")
                .body("status", equalTo(409)).body("marcador", equalTo(marcador));

        // O enviador continua a partir do marcador do 409.
        Map<String, Object> segunda = seguinte(marcador, 200, "Sep  7 21:41:00 orangepi app: b");
        enviar(log.chave(), segunda).statusCode(200);
        enviar(log.chave(), segunda).statusCode(409).body("marcador.posicao", equalTo(200));
        assertEquals(2, linhas(log).size());

        // O servidor não tem nada, mas a máquina acha que tem.
        Log vazio = criarLog();
        enviar(vazio.chave(), segunda).statusCode(409).body("marcador", nullValue());
        assertEquals(List.of(), linhas(vazio));
    }

    @Test
    void aMesmaPaginaAoMesmoTempoEhGravadaUmaVez() throws Exception {
        int copias = 4;
        try (ExecutorService envios = Executors.newFixedThreadPool(copias)) {
            for (int rodada = 0; rodada < 10; rodada++) {
                Log log = criarLog();
                Map<String, Object> pagina = primeira(100, LINHA);
                for (int numero = 1; numero <= 2; numero++) {
                    Map<String, Object> enviada = pagina;
                    var largada = new CyclicBarrier(copias);
                    Callable<Response> envio = () -> {
                        largada.await();
                        return enviar(log.chave(), enviada).extract().response();
                    };
                    List<Response> respostas = new ArrayList<>();
                    for (Future<Response> resposta : envios.invokeAll(Collections.nCopies(copias, envio))) {
                        respostas.add(resposta.get());
                    }
                    assertEquals(List.of(200, 409, 409, 409),
                            respostas.stream().map(Response::statusCode).sorted().toList());
                    assertEquals(1, respostas.stream().map(r -> r.path("marcador")).distinct().count());
                    assertEquals(numero, linhas(log).size());
                    pagina = seguinte(respostas.getFirst().path("marcador"), 200, LINHA);
                }
            }
        }
    }

    @Test
    void viradaDeAnoEmUmaPaginaOuUmaLinhaPorPagina() throws Exception {
        List<String> linhas = Files.readAllLines(Path.of("examples/syslog-virada-de-ano.log"));
        for (int tamanho : List.of(1, 3)) {
            Log log = criarLog();
            enviarTudo(log, linhas, tamanho, "2026-12-31T23:59:30");
            assertEquals(List.of("2026", "2026", "2027"),
                    linhas(log).stream().map(l -> l.split("\\|")[1].substring(0, 4)).toList());
        }
    }

    @Test
    void oTamanhoDaPaginaNaoMudaOConteudo() throws Exception {
        List<String> linhas = Files.readAllLines(Path.of("examples/syslog-orangepi.log"));
        List<List<String>> resultados = new ArrayList<>();
        for (int tamanho : List.of(1, 7, 1000)) {
            Log log = criarLog();
            enviarTudo(log, linhas, tamanho, INICIO);
            resultados.add(linhas(log));
        }
        assertEquals(linhas, resultados.getFirst().stream().map(l -> l.split("\\|", 4)[3]).toList());
        assertEquals(resultados.get(0), resultados.get(1));
        assertEquals(resultados.get(0), resultados.get(2));
    }

    @Test
    void textoEstranhoEhGravado() throws SQLException {
        Log log = criarLog();
        String corpo = Api.JSON.valueToTree(primeira(9, "", "a\0b", "fim\r", "#033[31mcor", "<b>'; drop table x"))
                .toString().replace("\"\",", "\"\",\"\\ud800x\",\"\\ud83d\\ude00\",");
        enviar(log.chave(), corpo).statusCode(200);
        assertEquals(List.of("", "\uFFFDx", "\uD83D\uDE00", "a\uFFFDb", "fim", "#033[31mcor", "<b>'; drop table x"),
                linhas(log).stream().map(l -> l.split("\\|", 4)[3]).toList());
    }

    @Test
    void semChaveNaoEntra() {
        Log log = criarLog();
        Map<String, Object> pagina = primeira(9, LINHA);
        for (String valor : List.of("", "Bearer", "Bearer x", "Basic " + log.chave(), log.chave(),
                "Bearer " + "A".repeat(43))) {
            given().header("Authorization", valor).contentType(ContentType.JSON).body(pagina).post(PAGINAS)
                    .then().statusCode(401).contentType("application/problem+json");
            given().header("Authorization", valor).get(MARCADOR).then().statusCode(401);
        }
        given().contentType(ContentType.JSON).body(pagina).post(PAGINAS).then().statusCode(401);

        String nova = given().post("/api/logs/" + log.id() + "/chave").then().extract().path("chave");
        enviar(log.chave(), pagina).statusCode(401);
        enviar(nova, pagina).statusCode(200);
        given().delete("/api/logs/" + log.id()).then().statusCode(204);
        enviar(nova, pagina).statusCode(401);
    }

    @Test
    void aChaveDeUmLogNaoGravaEmOutro() throws SQLException {
        Log um = criarLog();
        Log outro = criarLog();
        assertNotEquals(um.chave(), outro.chave());
        enviar(um.chave(), primeira(100, LINHA)).statusCode(200);
        assertEquals(1, linhas(um).size());
        assertEquals(List.of(), linhas(outro));
        marcador(outro.chave()).body("marcador", nullValue());

        Map<String, Object> escolhendo = primeira(100, LINHA);
        escolhendo.put("logId", outro.id());
        enviar(um.chave(), escolhendo).statusCode(400).body("detail", containsString("logId"));
    }

    @Test
    void nadaErradoPassaEmSilencio() throws SQLException {
        Log log = criarLog();
        enviar(log.chave(), "").statusCode(400);
        recusado(log, "linhas", List.of(), "linhas");
        recusado(log, "linhas", null, "linhas");
        recusado(log, "linhas", Stream.of(LINHA, null).toList(), "linhas[1]");
        recusado(log, "linhas", List.of("a\nb"), "linhas[0]");
        recusado(log, "arquivo", "../etc", "arquivo");
        recusado(log, "arquivo", null, "arquivo");
        recusado(log, "posicao", 0, "posicao");
        recusado(log, "posicao", null, "posicao");
        recusado(log, "dataReferencia", null, "dataReferencia");
        recusado(log, "dataReferencia", "+999999-01-01T00:00:00", "dataReferencia");
        recusado(log, "marcadorAnterior", Map.of("posicao", 1), "marcadorAnterior.arquivo");

        Map<String, Object> marcador = enviar(log.chave(), primeira(100, LINHA)).statusCode(200)
                .extract().path("marcador");
        enviar(log.chave(), seguinte(marcador, 100, LINHA)).statusCode(400).body("campo", equalTo("posicao"));
        Map<String, Object> outraData = seguinte(marcador, 200, LINHA);
        outraData.put("dataReferencia", "2025-09-07T21:40:01");
        enviar(log.chave(), outraData).statusCode(400).body("campo", equalTo("dataReferencia"));
        outraData.put("dataReferencia", INICIO);
        assertEquals(1, linhas(log).size());
        enviar(log.chave(), outraData).statusCode(200);
    }

    @Test
    void oOutroArquivoRecomecaAPosicao() throws SQLException {
        Log log = criarLog();
        Map<String, Object> marcador = enviar(log.chave(), primeira(100, LINHA)).extract().path("marcador");
        Map<String, Object> rotacionado = seguinte(marcador, 10, LINHA);
        rotacionado.put("arquivo", "ab".repeat(32));
        enviar(log.chave(), rotacionado).statusCode(200).body("marcador.posicao", equalTo(10));
        assertEquals(2, linhas(log).size());
    }

    @Test
    void limitesDeTamanho() throws SQLException {
        Log log = criarLog();
        int mega = 1024 * 1024;
        enviar(log.chave(), primeira(9, "é".repeat(mega / 2) + "a")).statusCode(413)
                .contentType("application/problem+json").body("detail", containsString("1 MB"));

        byte[] grande = " ".repeat(FiltroDaChave.MAXIMO_PEDIDO + 1).getBytes();
        com(log.chave()).contentType(ContentType.JSON).body(grande).post(PAGINAS).then().statusCode(413)
                .body("detail", containsString("8 MB"));
        // Sem Content-Length.
        com(log.chave()).contentType(ContentType.JSON).body(new ByteArrayInputStream(grande)).post(PAGINAS)
                .then().statusCode(413).body("detail", containsString("8 MB"));
        assertEquals(List.of(), linhas(log));

        enviar(log.chave(), primeira(9, "é".repeat(mega / 2))).statusCode(200);
    }

    private static void recusado(Log log, String campo, Object valor, String apontado) {
        Map<String, Object> pagina = primeira(100, LINHA);
        pagina.put(campo, valor);
        enviar(log.chave(), pagina).statusCode(400).body("campo", equalTo(apontado));
    }

    private static void enviarTudo(Log log, List<String> linhas, int tamanho, String data) throws IOException {
        Map<String, Object> marcador = null;
        for (int i = 0; i < linhas.size(); i += tamanho) {
            String[] pagina = linhas.subList(i, Math.min(i + tamanho, linhas.size())).toArray(String[]::new);
            Map<String, Object> pedido = marcador == null ? primeira(i + 1, pagina)
                    : seguinte(marcador, i + 1, pagina);
            if (marcador == null) {
                pedido.put("dataReferencia", data);
            }
            marcador = enviar(log.chave(), pedido).statusCode(200).extract().path("marcador");
        }
        assertTrue(marcador != null, "nada foi enviado");
    }

    private static Map<String, Object> primeira(int posicao, String... linhas) {
        Map<String, Object> pagina = seguinte(null, posicao, linhas);
        pagina.put("dataReferencia", INICIO);
        return pagina;
    }

    private static Map<String, Object> seguinte(Map<String, Object> marcador, int posicao, String... linhas) {
        Map<String, Object> pagina = new HashMap<>();
        pagina.put("marcadorAnterior", marcador);
        pagina.put("arquivo", ARQUIVO);
        pagina.put("posicao", posicao);
        pagina.put("linhas", List.of(linhas));
        return pagina;
    }

    private static ValidatableResponse enviar(String chave, Object pagina) {
        return com(chave).contentType(ContentType.JSON)
                .body(pagina instanceof String texto ? texto : Api.JSON.valueToTree(pagina).toString())
                .post(PAGINAS).then();
    }

    private static ValidatableResponse marcador(String chave) {
        return com(chave).get(MARCADOR).then();
    }

    private static io.restassured.specification.RequestSpecification com(String chave) {
        return given().header("Authorization", "Bearer " + chave);
    }

    private static Log criarLog() {
        ValidatableResponse criado = Api.enviarJson("/api/logs", Map.of("nome", "syslog",
                "maquina", "maquina-" + UUID.randomUUID(), "caminho", "/var/log/syslog",
                "tipoId", Api.criarTipoDeLog())).statusCode(201);
        return new Log(criado.extract().path("log.id"), criado.extract().path("chave"));
    }

    /** {@code numero|horario|situacao|texto}, na ordem de chegada. */
    private List<String> linhas(Log log) throws SQLException {
        try (Connection conexao = banco.getConnection();
                PreparedStatement consulta = conexao.prepareStatement("""
                        select numero || '|' || horario || '|' || situacao || '|' || texto from linha_log
                        where log_id = ?::uuid order by numero""")) {
            consulta.setString(1, log.id());
            List<String> linhas = new ArrayList<>();
            try (ResultSet resultado = consulta.executeQuery()) {
                while (resultado.next()) {
                    linhas.add(resultado.getString(1));
                }
            }
            return linhas;
        }
    }
}
