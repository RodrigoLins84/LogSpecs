package logspec.continuo;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ValidatableResponse;
import io.restassured.specification.RequestSpecification;
import jakarta.inject.Inject;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import javax.sql.DataSource;
import logspec.BancoDeTeste;
import org.junit.jupiter.api.Test;

@QuarkusTest
@WithTestResource(BancoDeTeste.class)
class PainelDeLogsTest {

    private static final String JAVA = "standalone.sh[10]: ";
    private static final String ERRO = JAVA + "21:00:00,000 ERROR [a.B] (t1) Falhou: java.lang.IllegalStateException: x";
    private static final String QUADRO = JAVA + "#011at a.B.c(B.java:1)";

    @Inject
    DataSource banco;

    @Inject
    Processador processador;

    @Test
    void resumoEContagemComAsTresSituacoes() {
        LogDeTeste log = new LogDeTeste(banco);
        String vazio = new LogDeTeste(banco).id.toString();
        log.enviar(em(0, "app: um"), em(1, ERRO), em(1, QUADRO), em(60, "app: dois"));
        fechar(log);
        log.enviar(em(120, "app: tres"));

        String doLog = "find { it.log.id == '" + log.id + "' }.";
        String doVazio = "find { it.log.id == '" + vazio + "' }.";
        given().get("/api/logs/resumo").then().statusCode(200)
                .body(doLog + "periodo.inicio", equalTo("2026-09-07T21:00:00"))
                .body(doLog + "periodo.fim", equalTo("2026-09-07T21:02:00"))
                .body(doLog + "linhas.total", equalTo(5)).body(doLog + "linhas.naoProcessadas", equalTo(1))
                .body(doLog + "linhas.processadas", equalTo(2)).body(doLog + "linhas.semRegra", equalTo(2))
                .body(doVazio + "periodo", nullValue()).body(doVazio + "linhas.total", equalTo(0));

        contagem(log, "2026-09-07T21:00:01", "2026-09-07T21:01:00").body("total", equalTo(3))
                .body("naoProcessadas", equalTo(0)).body("processadas", equalTo(2)).body("semRegra", equalTo(1));
        // A contagem aceita qualquer período.
        contagem(log, "2020-01-01T00:00:00", "2030-01-01T00:00:00").body("total", equalTo(5));

        given().get("/api/logs/" + log.id).then().statusCode(200).body("log.nome", equalTo("syslog"))
                .body("periodo.fim", equalTo("2026-09-07T21:02:00"));
        given().get("/api/logs/" + vazio).then().statusCode(200).body("periodo", nullValue());
    }

    @Test
    void osExtremosDoPeriodoEntram() {
        LogDeTeste log = new LogDeTeste(banco);
        log.enviar(em(9, "app: antes"), em(10, "app: inicio"), em(20, "app: fim"), em(21, "app: depois"),
                "2026-09-07T21:00:20.500000-03:00 h app: fracao");
        linhas(log, "2026-09-07T21:00:10", "2026-09-07T21:00:20").body("itens.numero", contains(2, 3))
                .body("total", equalTo(2));
        linhas(log, "2026-09-07T21:00:10", "2026-09-07T21:00:20.999999").body("itens.numero", contains(2, 3, 5));
        linhas(log, "2026-09-07T21:00:10", "2026-09-07T21:00:10").body("itens.numero", contains(2));
    }

    @Test
    void filtrosEPaginasNaOrdemDeChegada() {
        LogDeTeste log = new LogDeTeste(banco);
        log.enviar(IntStream.range(0, 10).mapToObj(i -> em(i, "app: item " + i)).toList());
        // O relógio da máquina voltou: a ordem continua a de chegada.
        log.enviar(em(3, "app: 100%_certo"), em(4, ERRO), em(4, QUADRO));
        fechar(log);

        pagina(log, 0, 4).body("itens.numero", contains(1, 2, 3, 4)).body("total", equalTo(13));
        pagina(log, 3, 4).body("itens.numero", contains(13)).body("total", equalTo(13));
        pagina(log, 9, 4).body("itens", empty()).body("total", equalTo(13));

        dia(given().queryParam("situacao", "PROCESSADA"), log).body("itens.numero", contains(12, 13))
                .body("itens.severidade", contains("ERRO", "ERRO"));
        dia(given().queryParam("situacao", "PROCESSADA", "SEM_REGRA"), log).body("total", equalTo(13));
        dia(given().queryParam("situacao", "NAO_PROCESSADA"), log).body("total", equalTo(0));
        dia(given().queryParam("texto", "ITEM 7"), log).body("itens.numero", contains(8));
        // % e _ valem como texto.
        dia(given().queryParam("texto", "%_"), log).body("itens.numero", contains(11));
        dia(given().queryParam("texto", "item").queryParam("situacao", "PROCESSADA"), log).body("total", equalTo(0));
    }

    @Test
    void linhaCompridaCoresEHtml() {
        LogDeTeste log = new LogDeTeste(banco);
        String comprida = "x".repeat(5000) + "fim";
        log.enviar(em(0, "app: " + comprida), em(1, "app: #033[31m<b>vermelho</b>#033[0m"));
        linhas(log, "2026-09-07T00:00:00", "2026-09-07T23:59:59").body("itens.cortada", contains(true, false))
                .body("itens[0].texto.length()", equalTo(PainelDeLogs.MAXIMO_DE_CARACTERES))
                .body("itens[1].texto", equalTo(em(1, "app: <b>vermelho</b>")));
        detalhe(log, 1).body("linha.texto", equalTo(em(0, "app: " + comprida))).body("linha.cortada", equalTo(false));
    }

    @Test
    void detalheComOEventoEAsLinhasDoGrupo() {
        LogDeTeste log = new LogDeTeste(banco);
        log.enviar("sem cabecalho", em(1, ERRO), em(1, QUADRO), em(60, "app: solta"));
        fechar(log);
        log.enviar(em(120, "app: nova"));

        detalhe(log, 3).body("linha.numero", equalTo(3)).body("evento.linhas.numero", contains(2, 3))
                .body("evento.quantidadeDeLinhas", equalTo(2)).body("evento.regra", equalTo("excecao_java"))
                .body("evento.nomeDaRegra", equalTo("Exceção Java com stack trace"))
                .body("evento.severidade", equalTo("ERRO")).body("evento.pid", equalTo("10"))
                .body("evento.versao", equalTo(1)).body("evento.conjunto", containsString("teste-"));
        detalhe(log, 4).body("evento.regra", nullValue()).body("evento.nomeDaRegra", equalTo(""))
                .body("evento.linhas", hasSize(1));
        detalhe(log, 1).body("linha.situacao", equalTo("SEM_REGRA")).body("evento", nullValue());
        detalhe(log, 5).body("linha.situacao", equalTo("NAO_PROCESSADA")).body("evento", nullValue());
        given().get("/api/logs/" + log.id + "/linhas/6").then().statusCode(404);
        // A linha de outro log não aparece.
        given().get("/api/logs/" + new LogDeTeste(banco).id + "/linhas/1").then().statusCode(404);
    }

    @Test
    void filtraPelaSeveridadeDoEvento() {
        LogDeTeste log = new LogDeTeste(banco);
        log.enviar(em(0, "app: um"), em(1, ERRO), em(1, QUADRO));
        fechar(log);
        log.enviar(em(2, "app: pendente"));
        // Todas as linhas do stack trace, e não só a primeira.
        dia(given().queryParam("severidade", "ERRO"), log).body("itens.numero", contains(2, 3))
                .body("total", equalTo(2));
        // A que ainda não tem evento não tem severidade.
        dia(given().queryParam("severidade", "ERRO", "INFO"), log).body("itens.numero", contains(1, 2, 3));
        dia(given().queryParam("severidade", "ERRO").queryParam("situacao", "SEM_REGRA"), log)
                .body("total", equalTo(0));
        dia(given().queryParam("severidade", "CRITICO"), log).body("total", equalTo(0));

        pedir(log, "contagem-por-severidade", "2026-09-07T00:00:00", "2026-09-07T23:59:59").statusCode(200)
                .body("critico", equalTo(0)).body("erro", equalTo(2)).body("aviso", equalTo(0))
                .body("info", equalTo(1)).body("semSeveridade", equalTo(1));
        pedir(log, "contagem-por-severidade", "2026-09-07T21:00:01", "2026-09-07T21:00:01").statusCode(200)
                .body("erro", equalTo(2)).body("info", equalTo(0)).body("semSeveridade", equalTo(0));
    }

    @Test
    void pedidoInvalido() {
        LogDeTeste log = new LogDeTeste(banco);
        String hora = "2026-09-07T21:00:00";
        for (String consulta : List.of("linhas", "contagem", "contagem-por-severidade")) {
            pedir(log, consulta, null, hora).statusCode(400).body("campo", equalTo("de"));
            pedir(log, consulta, hora, null).statusCode(400).body("campo", equalTo("ate"));
            pedir(log, consulta, hora, "2026-09-07T20:59:59").statusCode(400).body("campo", equalTo("ate"));
            pedir(log, consulta, "ontem", hora).statusCode(400).body("detail", containsString("\"de\""));
            pedir(log, consulta, hora, "+999999-01-01T00:00:00").statusCode(400).body("campo", equalTo("ate"));
            given().queryParam("de", hora).queryParam("ate", hora)
                    .get("/api/logs/" + UUID.randomUUID() + "/" + consulta).then().statusCode(404);
        }
        given().get("/api/logs/" + UUID.randomUUID()).then().statusCode(404);
        dia(given().queryParam("situacao", "OUTRA"), log, 400).body("detail", containsString("OUTRA"));
        dia(given().queryParam("severidade", "OUTRA"), log, 400).body("detail", containsString("OUTRA"));
        dia(given().queryParam("texto", "a\0b"), log, 400);
        dia(given().queryParam("tamanho", "501"), log, 400);
    }

    @Test
    void noMaximo24HorasDeLinhasPorVez() {
        LogDeTeste log = new LogDeTeste(banco);
        linhas(log, "2026-09-07T10:00:00", "2026-09-08T10:00:00").body("total", equalTo(0));
        pedir(log, "linhas", "2026-09-07T10:00:00", "2026-09-08T10:00:01").statusCode(400)
                .body("campo", equalTo("ate")).body("detail", containsString("24 horas"));
        pedir(log, "contagem", "2026-09-07T10:00:00", "2026-09-08T10:00:01").statusCode(200);
    }

    private static ValidatableResponse pagina(LogDeTeste log, int pagina, int tamanho) {
        return dia(given().queryParam("pagina", pagina).queryParam("tamanho", tamanho), log);
    }

    private static ValidatableResponse dia(RequestSpecification filtro, LogDeTeste log) {
        return dia(filtro, log, 200);
    }

    private static ValidatableResponse dia(RequestSpecification filtro, LogDeTeste log, int situacao) {
        return filtro.queryParam("de", "2026-09-07T00:00:00").queryParam("ate", "2026-09-07T23:59:59")
                .get("/api/logs/" + log.id + "/linhas").then().statusCode(situacao);
    }

    private static ValidatableResponse linhas(LogDeTeste log, String de, String ate) {
        return pedir(log, "linhas", de, ate).statusCode(200);
    }

    private static ValidatableResponse contagem(LogDeTeste log, String de, String ate) {
        return pedir(log, "contagem", de, ate).statusCode(200);
    }

    private static ValidatableResponse pedir(LogDeTeste log, String consulta, String de, String ate) {
        RequestSpecification pedido = given();
        if (de != null) {
            pedido.queryParam("de", de);
        }
        if (ate != null) {
            pedido.queryParam("ate", ate);
        }
        return pedido.get("/api/logs/" + log.id + "/" + consulta).then();
    }

    private static ValidatableResponse detalhe(LogDeTeste log, long numero) {
        return given().get("/api/logs/" + log.id + "/linhas/" + numero).then().statusCode(200);
    }

    private void fechar(LogDeTeste log) {
        log.ultimoRecebimentoHa(3600);
        while (processador.processarLote(log.id, () -> false)) {
            // segue até o fim
        }
    }

    private static String em(int segundo, String resto) {
        return ProcessadorTest.em(segundo, resto);
    }
}
