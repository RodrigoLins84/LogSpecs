package logspec.continuo;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.notNullValue;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ValidatableResponse;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import logspec.Api;
import logspec.BancoDeTeste;
import org.junit.jupiter.api.Test;

@QuarkusTest
@WithTestResource(BancoDeTeste.class)
class AnaliseDoPeriodoTest {

    private static final String JAVA = "standalone.sh[10]: ";

    @Inject
    DataSource banco;

    @Test
    void analisaSoAsLinhasDoPeriodoComAVersaoMaisNova() {
        LogDeTeste log = new LogDeTeste(banco);
        log.enviar("Sep  7 21:00:00 h app: antes", "Sep  7 21:00:01 h app: início é aqui",
                "Sep  7 21:00:02 h " + JAVA + "21:00:02,000 ERROR [a.B] (t1) Falhou: java.lang.IllegalStateException: x",
                "Sep  7 21:00:02 h " + JAVA + "#011at a.B.c(B.java:1)", "", "Sep  7 21:00:03 h app: #033[31mfim#033[0m",
                "Sep  7 21:00:04 h app: depois");
        Api.enviarJson("/api/conjuntos/" + log.conjunto + "/versoes", Map.of("versaoBase", 1, "regras", log.regras))
                .statusCode(201);

        // Não depende de as linhas já terem sido processadas.
        String analise = analisar(log.id, "2026-09-07T21:00:01", "2026-09-07T21:00:03").statusCode(202)
                .body("regras.conjuntoId", equalTo(log.conjunto)).body("regras.numero", equalTo(2))
                .body("dataReferencia", equalTo("2026-09-07"))
                .body("arquivos.nome", contains("syslog, 2026-09-07 21:00:01 a 2026-09-07 21:00:03.gz"))
                .extract().path("id");
        Api.esperar(analise, "CONCLUIDA");

        given().get("/api/analises/" + analise).then().body("inicioLog", equalTo("2026-09-07T21:00:01"))
                .body("fimLog", equalTo("2026-09-07T21:00:03")).body("totais", notNullValue());
        given().get("/api/analises/" + analise + "/eventos").then()
                .body("itens.mensagem.first()", equalTo("início é aqui")).body("total", equalTo(3))
                .body("itens.quantidadeLinhas", equalTo(List.of(1, 2, 1)))
                .body("itens.mensagem.last()", equalTo("fim"));

        // A cópia não depende do log.
        given().delete("/api/logs/" + log.id).then().statusCode(204);
        given().get("/api/analises/" + analise + "/linhas").then().statusCode(200);
    }

    @Test
    void recusaPeriodoVazioOuInvalido() {
        LogDeTeste log = new LogDeTeste(banco);
        log.enviar("Sep  7 21:00:00 h app: uma");
        String hora = "2026-09-07T21:00:00";
        analisar(log.id, "2025-01-01T00:00:00", "2025-01-02T00:00:00").statusCode(422)
                .body("detail", containsString("Não há linhas"));
        analisar(log.id, hora, "2026-09-07T20:00:00").statusCode(400).body("campo", equalTo("ate"));
        Api.enviarJson("/api/logs/" + log.id + "/analises", "{}").statusCode(400).body("campo", equalTo("de"));
        analisar(UUID.randomUUID(), hora, hora).statusCode(404);
    }

    private static ValidatableResponse analisar(UUID log, String de, String ate) {
        return Api.enviarJson("/api/logs/" + log + "/analises", Map.of("de", de, "ate", ate));
    }
}
