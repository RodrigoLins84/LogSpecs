package logspec.continuo;

import static io.restassured.RestAssured.given;
import static logspec.Api.alterarJson;
import static logspec.Api.criarTipoDeLog;
import static logspec.Api.enviarJson;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ValidatableResponse;
import jakarta.inject.Inject;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;
import javax.sql.DataSource;
import logspec.BancoDeTeste;
import org.junit.jupiter.api.Test;

@QuarkusTest
@WithTestResource(BancoDeTeste.class)
class LogsRecursoTest {

    private static final String LOGS = "/api/logs";

    @Inject
    DataSource banco;

    @Test
    void duasMaquinasComOMesmoNomeEOMesmoArquivo() {
        String tipo = criarTipoDeLog();
        String maquina = "orangepi-" + UUID.randomUUID();
        ValidatableResponse atanasio = criar(dados("syslog_atanasio", maquina, tipo)).statusCode(201)
                .header("Cache-Control", equalTo("no-store"))
                .body("log.nome", equalTo("syslog_atanasio")).body("log.maquina", equalTo(maquina))
                .body("log.caminho", equalTo("/var/log/syslog")).body("log.tipo.id", equalTo(tipo))
                .body("log.ultimoRecebimento", nullValue());
        ValidatableResponse patio = criar(dados("syslog_patioestacao", maquina, tipo)).statusCode(201);
        assertNotEquals(chave(atanasio), chave(patio));
        assertTrue(chave(patio).matches("[A-Za-z0-9_-]{43}"), "256 bits em base64url");
    }

    @Test
    void aMesmaMaquinaNaoRepeteONomeDoLog() {
        String tipo = criarTipoDeLog();
        String maquina = "maquina-" + UUID.randomUUID();
        criar(dados("syslog", maquina, tipo)).statusCode(201);
        criar(dados(" syslog ", maquina, tipo)).statusCode(409).contentType("application/problem+json")
                .body("campo", equalTo("nome")).body("detail", containsString(maquina));
        criar(dados("syslog", maquina + "-2", tipo)).statusCode(201);

        String outro = criar(dados("kern.log", maquina, tipo)).extract().path("log.id");
        alterarJson(LOGS + "/" + outro, dados("syslog", maquina, tipo)).statusCode(409)
                .body("campo", equalTo("nome"));
    }

    @Test
    void alterarMantemAChaveETrocarAMuda() throws Exception {
        String maquina = "maquina-" + UUID.randomUUID();
        ValidatableResponse criado = criar(dados("syslog", maquina, criarTipoDeLog())).statusCode(201);
        String id = criado.extract().path("log.id");
        assertEquals(sha256(chave(criado)), chaveGravada(id));

        String outroTipo = criarTipoDeLog();
        alterarJson(LOGS + "/" + id, dados("syslog_novo", maquina, outroTipo)).statusCode(200)
                .body("nome", equalTo("syslog_novo")).body("tipo.id", equalTo(outroTipo)).body("chave", nullValue());
        assertEquals(sha256(chave(criado)), chaveGravada(id));

        ValidatableResponse trocada = given().post(LOGS + "/" + id + "/chave").then().statusCode(200)
                .header("Cache-Control", equalTo("no-store")).body("log.id", equalTo(id));
        assertNotEquals(chave(criado), chave(trocada));
        assertEquals(sha256(chave(trocada)), chaveGravada(id));
    }

    @Test
    void aChaveNaoFicaNoBancoNemNoLogNemNasConsultas() throws Exception {
        var registros = new ConcurrentLinkedQueue<String>();
        Handler escuta = new Handler() {
            private final SimpleFormatter formato = new SimpleFormatter();

            @Override
            public void publish(LogRecord registro) {
                registros.add(formato.format(registro));
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        Logger raiz = Logger.getLogger("");
        Logger hibernate = Logger.getLogger("org.hibernate.SQL");
        Level nivel = hibernate.getLevel();
        List<String> chaves = new ArrayList<>();
        raiz.addHandler(escuta);
        hibernate.setLevel(Level.ALL);
        String id;
        try {
            Map<String, String> dados = dados("syslog", "maquina-" + UUID.randomUUID(), criarTipoDeLog());
            ValidatableResponse criado = criar(dados).statusCode(201);
            id = criado.extract().path("log.id");
            chaves.add(chave(criado));
            chaves.add(chave(given().post(LOGS + "/" + id + "/chave").then().statusCode(200)));
            criar(dados).statusCode(409);
        } finally {
            raiz.removeHandler(escuta);
            hibernate.setLevel(nivel);
        }
        assertTrue(registros.stream().anyMatch(r -> r.contains("log_maquina")), "a escuta do log não funcionou");

        String consulta = given().get(LOGS).then().statusCode(200).body("id", hasItem(id)).extract().asString();
        String conteudo = conteudoDoBanco();
        assertTrue(conteudo.contains(id), "a leitura do banco não funcionou");
        for (String chave : chaves) {
            assertFalse(consulta.contains(chave), "consulta");
            assertFalse(conteudo.contains(chave), "banco");
            assertFalse(registros.stream().anyMatch(r -> r.contains(chave)), "log do aplicativo");
        }
        assertFalse(consulta.contains(chaveGravada(id)), "nem o SHA-256 sai na consulta");
    }

    @Test
    void tipoEmUsoNaoPodeSerExcluido() {
        String tipo = criarTipoDeLog();
        String maquina = "maquina-" + UUID.randomUUID();
        List<String> logs = new ArrayList<>();
        logs.add(criar(dados("syslog_atanasio", maquina, tipo)).extract().path("log.id"));
        logs.add(criar(dados("syslog_patioestacao", maquina, tipo)).extract().path("log.id"));

        given().delete("/api/tipos-de-log/" + tipo).then().statusCode(409).contentType("application/problem+json")
                .body("detail", containsString("syslog_atanasio (" + maquina + ")"))
                .body("detail", containsString("syslog_patioestacao (" + maquina + ")"));

        for (String log : logs) {
            given().delete(LOGS + "/" + log).then().statusCode(204);
        }
        given().get(LOGS).then().body("id", not(hasItem(logs.get(0))));
        given().delete("/api/tipos-de-log/" + tipo).then().statusCode(204);
    }

    @Test
    void nadaErradoPassaEmSilencio() {
        String tipo = criarTipoDeLog();
        Map<String, String> certo = dados("syslog", "maquina-" + UUID.randomUUID(), tipo);
        enviarJson(LOGS, "").statusCode(400);
        for (String nome : List.of("", "com espaço", "a;b", "../a", "-a", "$(a)", "a\nb", "a".repeat(81))) {
            recusado(certo, "nome", nome);
        }
        recusado(certo, "maquina", " ");
        recusado(certo, "maquina", "a\0b");
        for (String caminho : List.of("", "syslog", "/var/log/", "/var/log/a\nchave=x")) {
            recusado(certo, "caminho", caminho);
        }
        recusado(certo, "tipoId", UUID.randomUUID().toString());
        var semTipo = new HashMap<>(certo);
        semTipo.remove("tipoId");
        criar(semTipo).statusCode(400).body("campo", equalTo("tipoId"));

        String nenhum = LOGS + "/" + UUID.randomUUID();
        alterarJson(nenhum, certo).statusCode(404);
        given().delete(nenhum).then().statusCode(404);
        given().post(nenhum + "/chave").then().statusCode(404);
    }

    private static void recusado(Map<String, String> certo, String campo, String valor) {
        var errado = new HashMap<>(certo);
        errado.put(campo, valor);
        criar(errado).statusCode(400).body("campo", equalTo(campo));
    }

    private static Map<String, String> dados(String nome, String maquina, String tipo) {
        return Map.of("nome", nome, "maquina", maquina, "caminho", "/var/log/syslog", "tipoId", tipo);
    }

    private static ValidatableResponse criar(Map<String, String> dados) {
        return enviarJson(LOGS, dados);
    }

    private static String chave(ValidatableResponse resposta) {
        return resposta.extract().path("chave");
    }

    private static String sha256(String texto) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(texto.getBytes()));
    }

    private String chaveGravada(String id) throws SQLException {
        return textos("select chave_sha256 from log_maquina where id = '" + id + "'").getFirst();
    }

    /** Todas as colunas de todas as tabelas. */
    private String conteudoDoBanco() throws SQLException {
        StringBuilder tudo = new StringBuilder();
        for (String tabela : textos("select table_name from information_schema.tables where table_schema = 'public'")) {
            textos("select t::text from " + tabela + " t").forEach(tudo::append);
        }
        return tudo.toString();
    }

    private List<String> textos(String sql) throws SQLException {
        try (Connection conexao = banco.getConnection();
                Statement consulta = conexao.createStatement();
                ResultSet linhas = consulta.executeQuery(sql)) {
            List<String> textos = new ArrayList<>();
            while (linhas.next()) {
                textos.add(linhas.getString(1));
            }
            return textos;
        }
    }
}
