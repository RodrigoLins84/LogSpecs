package logspec.continuo;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ValidatableResponse;
import jakarta.inject.Inject;
import java.io.IOException;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import javax.sql.DataSource;
import logspec.Api;
import logspec.BancoDeTeste;
import org.junit.jupiter.api.Test;

@QuarkusTest
@WithTestResource(BancoDeTeste.class)
class ReprocessamentoTest {

    private static final String JAVA = "standalone.sh[10]: ";
    private static final String ERRO = JAVA + "21:00:00,000 ERROR [a.B] (t1) Falhou: java.lang.IllegalStateException: x";
    private static final String QUADRO = JAVA + "#011at a.B.c(B.java:1)";

    @Inject
    DataSource banco;

    @Inject
    Processador processador;

    @Test
    void regraNovaSoMudaLinhasAntigasDepoisDeReprocessarOPeriodo() {
        LogDeTeste log = new LogDeTeste(banco);
        log.enviar(em(0, "app: um"), em(60, "app: dois"), em(120, "app: tres"));
        fechar(log);
        List<String> antes = eventos(log);
        assertEquals(Collections.nCopies(3, "SEM_REGRA"), log.situacoes());

        reconhecerApp(log);
        log.enviar(em(180, "app: quatro"));
        fechar(log);
        assertEquals(antes, eventos(log).subList(0, 3));
        assertEquals(List.of("SEM_REGRA", "SEM_REGRA", "SEM_REGRA", "PROCESSADA"), log.situacoes());

        // Os dois extremos entram, e o resto não muda.
        reprocessar(log, "2026-09-07T21:01:00", "2026-09-07T21:02:00").statusCode(202).body("linhas", equalTo(2))
                .body("de", equalTo("2026-09-07T21:01:00")).body("ate", equalTo("2026-09-07T21:02:00"));
        assertEquals(List.of("SEM_REGRA", "NAO_PROCESSADA", "NAO_PROCESSADA", "PROCESSADA"), log.situacoes());
        fechar(log);
        assertEquals(List.of("SEM_REGRA", "PROCESSADA", "PROCESSADA", "PROCESSADA"), log.situacoes());
        assertEquals(antes.getFirst(), eventos(log).getFirst());
        assertEquals(List.of("um|1|null", "dois|2|app", "tres|2|app", "quatro|2|app"), log.consultar("""
                select e.mensagem, v.numero, e.regra from evento_continuo e
                join versao_regras v on v.id = e.versao_regras_id where e.log_id = ? order by e.ocorrido_em"""));
    }

    @Test
    void oPeriodoCresceAteCaberemOsEventosInteiros() {
        LogDeTeste log = new LogDeTeste(banco);
        // O grupo do PID 20 começa antes e o do PID 10 acaba depois do segundo 2.
        log.enviar(em(0, "app: antes"), em(1, ERRO.replace("[10]", "[20]")), em(2, ERRO),
                em(2, QUADRO.replace("[10]", "[20]")), em(3, QUADRO), em(60, "app: depois"));
        fechar(log);
        assertEquals(List.of("1", "2,4", "3,5", "6"), log.linhasDosEventos());
        List<String> antes = eventos(log);

        reprocessar(log, "2026-09-07T21:00:02", "2026-09-07T21:00:02").statusCode(202).body("linhas", equalTo(4))
                .body("de", equalTo("2026-09-07T21:00:01")).body("ate", equalTo("2026-09-07T21:00:03"));
        assertEquals(List.of("1", "6"), log.linhasDosEventos());
        assertEquals(List.of(antes.get(0), antes.get(3)), eventos(log));

        fechar(log);
        assertEquals(List.of("1", "2,4", "3,5", "6"), log.linhasDosEventos());
    }

    /** Com as mesmas regras, reprocessar qualquer período não muda nada, mesmo com linhas novas chegando. */
    @Test
    void reprocessarPeriodosSorteadosDaOMesmoResultado() throws IOException {
        List<String> linhas = Files.readAllLines(ProcessadorTest.EXEMPLO);
        LogDeTeste log = new LogDeTeste(banco);
        Random sorte = new Random(15);
        int comLinhas = 0;
        for (int i = 0; i < linhas.size(); i += 11) {
            log.enviar(linhas.subList(i, Math.min(i + 11, linhas.size())));
            LocalDateTime de = LocalDateTime.parse("2026-09-07T21:40:00").plusSeconds(sorte.nextInt(1500));
            int devolvidas = reprocessar(log, de.toString(), de.plusSeconds(sorte.nextInt(300)).toString())
                    .statusCode(202).extract().path("linhas");
            comLinhas += devolvidas > 0 ? 1 : 0;
            if (sorte.nextInt(3) > 0) {
                processar(log);
            }
        }
        assertTrue(comLinhas > 5, "quase nenhum período tinha linhas: " + comLinhas);
        fechar(log);

        log.conferir(linhas);
    }

    @Test
    void periodoSemLinhasNaoMudaNada() {
        LogDeTeste log = new LogDeTeste(banco);
        log.enviar(em(0, "app: um"));
        fechar(log);
        reprocessar(log, "2025-01-01T00:00:00", "2025-01-02T00:00:00").statusCode(202).body("linhas", equalTo(0))
                .body("de", nullValue()).body("ate", nullValue());
        assertEquals(List.of("SEM_REGRA"), log.situacoes());
    }

    @Test
    void pedidoInvalido() {
        LogDeTeste log = new LogDeTeste(banco);
        String hora = "2026-09-07T21:00:00";
        reprocessar(log, null, hora).statusCode(400).body("campo", equalTo("de"));
        reprocessar(log, hora, null).statusCode(400).body("campo", equalTo("ate"));
        reprocessar(log, hora, "2026-09-07T20:59:59").statusCode(400).body("campo", equalTo("ate"));
        reprocessar(log, "ontem", hora).statusCode(400).body("detail", containsString("no pedido: de"));
        reprocessar(log, "-999999-01-01T00:00:00", hora).statusCode(400).body("campo", equalTo("de"));
        reprocessar(log, hora, "+999999-01-01T00:00:00").statusCode(400).body("campo", equalTo("ate"));
        Api.enviarJson("/api/logs/" + UUID.randomUUID() + "/reprocessamento", Map.of("de", hora, "ate", hora))
                .statusCode(404);
    }

    private static ValidatableResponse reprocessar(LogDeTeste log, String de, String ate) {
        Map<String, String> periodo = new HashMap<>();
        periodo.put("de", de);
        periodo.put("ate", ate);
        return Api.enviarJson("/api/logs/" + log.id + "/reprocessamento", periodo);
    }

    /** Salva a versão 2, com uma regra para o processo {@code app}. */
    private static void reconhecerApp(LogDeTeste log) {
        ObjectNode regras = log.regras.deepCopy();
        ObjectNode nova = regras.withArray("regras").get(regras.withArray("regras").size() - 1).deepCopy();
        nova.put("id", "app").put("nome", "Mensagem do app").withObject("quando").putArray("processos").add("app");
        regras.withArray("regras").add(nova);
        Api.enviarJson("/api/conjuntos/" + log.conjunto + "/versoes", Map.of("versaoBase", 1, "regras", regras))
                .statusCode(201);
    }

    private static List<String> eventos(LogDeTeste log) {
        return log.consultar("select * from evento_continuo where log_id = ? order by ocorrido_em, id");
    }

    private void processar(LogDeTeste log) {
        while (processador.processarLote(log.id, () -> false)) {
            // segue até o fim
        }
    }

    private void fechar(LogDeTeste log) {
        log.ultimoRecebimentoHa(3600);
        processar(log);
    }

    private static String em(int segundo, String resto) {
        return ProcessadorTest.em(segundo, resto);
    }
}
