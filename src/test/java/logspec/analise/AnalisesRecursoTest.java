package logspec.analise;

import static io.restassured.RestAssured.given;
import static logspec.Api.analisar;
import static logspec.Api.criarConjunto;
import static logspec.Api.enviarJson;
import static logspec.Api.enviarLog;
import static logspec.Api.esperar;
import static logspec.Api.logDeExemplo;
import static logspec.Api.regras;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.GZIPOutputStream;
import javax.sql.DataSource;
import logspec.BancoDeTeste;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

@QuarkusTest
@WithTestResource(BancoDeTeste.class)
class AnalisesRecursoTest {

    private static final Path PASTA = Path.of("target/dados-de-teste/arquivos");
    private static final Path ENVIOS = Path.of("target/dados-de-teste/envios");

    private static String versao;

    @Inject
    DataSource banco;
    @Inject
    FilaAnalises fila;

    /** Não é um {@code @BeforeAll}: nele o RestAssured ainda não sabe a porta. */
    @BeforeEach
    void criarRegras() {
        versao = versao == null ? criarConjunto(regras()) : versao;
    }

    @Test
    void enviaEAcompanhaAteConcluir() {
        String id = enviarLog(versao, "2026-09-08", "syslog", logDeExemplo()).statusCode(202)
                .body("arquivos[0].nome", equalTo("syslog"))
                .body("arquivos[0].tamanho", equalTo(logDeExemplo().length))
                .extract().path("id");
        esperar(id, "CONCLUIDA");

        given().get("/api/analises/" + id).then().statusCode(200)
                .body("inicioLog", equalTo("2026-09-07T21:40:01")).body("fimLog", equalTo("2026-09-07T22:09:59"))
                .body("totais.eventos", equalTo(263)).body("porSeveridade.CRITICO", equalTo(1))
                .body("regras.numero", equalTo(1)).body("regras.id", equalTo(versao)).body("erro", nullValue());
        given().get("/api/analises").then().statusCode(200)
                .body("id", hasItem(id)).body("find { it.id == '" + id + "' }.totais.linhas", equalTo(275));
    }

    @Test
    void variosArquivosFicamNaOrdemDoEnvioEAceitamGz() throws IOException {
        String[] linhas = new String(logDeExemplo(), StandardCharsets.UTF_8).split("(?<=\n)");
        String primeira = Stream.of(linhas).limit(150).collect(Collectors.joining());
        String segunda = Stream.of(linhas).skip(150).collect(Collectors.joining());

        String id = given().multiPart("arquivos", "syslog.2.gz", gzip(primeira))
                .multiPart("arquivos", "syslog.1", segunda.getBytes(StandardCharsets.UTF_8))
                .multiPart("versaoRegrasId", versao).multiPart("dataReferencia", "2026-09-08")
                .post("/api/analises").then().statusCode(202)
                .body("arquivos.nome", contains("syslog.2.gz", "syslog.1")).extract().path("id");
        esperar(id, "CONCLUIDA");

        given().get("/api/analises/" + id).then().body("totais.linhas", equalTo(275));
    }

    @Test
    void nomeComCaminhoNaoEscreveForaDaPasta() throws IOException {
        Set<Path> antes = arquivos();
        // De dados/arquivos e de dados/envios, "../../x" cairia nestas pastas.
        List<Path> alvos = List.of(Path.of("x"), Path.of("target/x"), Path.of("target/dados-de-teste/x"));

        for (String nome : List.of("../../x", "/tmp/logspec-nao-pode-existir", "..\\..\\x")) {
            enviarLog(versao, "2026-09-08", nome, logDeExemplo()).statusCode(202);
        }

        alvos.forEach(alvo -> assertTrue(Files.notExists(alvo), alvo::toString));
        assertTrue(Files.notExists(Path.of("/tmp/logspec-nao-pode-existir")));
        Set<Path> novos = arquivos();
        novos.removeAll(antes);
        assertEquals(3, novos.size());
        novos.forEach(novo -> UUID.fromString(novo.getFileName().toString()));
    }

    @Test
    void envioRecusadoNaoDeixaArquivos() throws IOException {
        Set<Path> antes = arquivos();
        byte[] linhaGigante = new byte[2 * 1024 * 1024];

        given().multiPart("arquivos", "bom", logDeExemplo()).multiPart("arquivos", "ruim", gzip(linhaGigante))
                .multiPart("versaoRegrasId", versao).multiPart("dataReferencia", "2026-09-08")
                .post("/api/analises").then().statusCode(400)
                .contentType("application/problem+json").body("detail", containsString("\"ruim\""));

        assertEquals(antes, arquivos());
        try (Stream<Path> temporarios = Files.list(ENVIOS)) {
            assertEquals(List.of(), temporarios.toList());
        }
    }

    @Test
    void pedidoIncompletoOuInvalido() {
        given().multiPart("versaoRegrasId", versao).multiPart("dataReferencia", "2026-09-08")
                .post("/api/analises").then().statusCode(400).body("detail", containsString("arquivos"));
        enviarLog("abc", "2026-09-08", "a", logDeExemplo()).statusCode(400)
                .body("detail", containsString("versaoRegrasId"));
        enviarLog(UUID.randomUUID().toString(), "2026-09-08", "a", logDeExemplo()).statusCode(400)
                .body("detail", containsString("não encontrada"));
        enviarLog(versao, "08/09/2026", "a", logDeExemplo()).statusCode(400)
                .body("detail", containsString("dataReferencia"));
        given().get("/api/analises/" + UUID.randomUUID()).then().statusCode(404);
    }

    @Test
    void umaAnalisePorVezNaOrdemDeChegada() throws SQLException {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            ids.add(enviarLog(versao, "2026-09-08", "syslog", logDeExemplo()).statusCode(202).extract().path("id"));
        }
        ids.forEach(id -> esperar(id, "CONCLUIDA"));

        assertEquals(ids, textos("select id from analise where id::text in ('" + String.join("','", ids)
                + "') order by concluida_em"));
    }

    @Test
    void reinicioFalhaAInterrompidaEContinuaAFila() throws SQLException {
        String interrompida = analisar(versao, logDeExemplo());
        String naFila = analisar(versao, logDeExemplo());
        executar("delete from evento where analise_id = '" + naFila + "'");
        executar("update analise set situacao = 'PROCESSANDO', concluida_em = null where id = '" + interrompida + "'");
        executar("update analise set situacao = 'NA_FILA', concluida_em = null where id = '" + naFila + "'");

        fila.recuperar();

        esperar(naFila, "CONCLUIDA");
        given().get("/api/analises/" + interrompida).then()
                .body("situacao", equalTo("FALHOU")).body("erro", containsString("reiniciado"));
    }

    @Test
    void falhaNoMeioNaoDeixaEventosNemParaAFila() throws Exception {
        String id = analisar(versao, logDeExemplo());
        executar("delete from evento where analise_id = '" + id + "'");
        String caminho = textos("select caminho from arquivo_log where analise_id = '" + id + "'").getFirst();
        Files.delete(PASTA.resolve(caminho));

        executar("update analise set situacao = 'NA_FILA' where id = '" + id + "'");
        fila.acordar();

        esperar(id, "FALHOU");
        given().get("/api/analises/" + id).then().body("erro", containsString("não está mais no disco"));
        assertEquals(List.of("0"), textos("select count(*) from evento where analise_id = '" + id + "'"));
        analisar(versao, logDeExemplo());
    }

    @Test
    void analiseEmProcessamentoNaoPodeSerExcluida() throws SQLException {
        String id = analisar(versao, logDeExemplo());
        executar("update analise set situacao = 'PROCESSANDO' where id = '" + id + "'");

        given().delete("/api/analises/" + id).then().statusCode(409);

        executar("update analise set situacao = 'CONCLUIDA' where id = '" + id + "'");
        given().delete("/api/analises/" + id).then().statusCode(204);
    }

    @Test
    void reprocessaComOutraVersaoEOsArquivosSaemComAUltima() throws Exception {
        Set<Path> antes = arquivos();
        String original = analisar(versao, logDeExemplo());
        var semRegras = regras();
        semRegras.withArray("regras").removeAll();
        semRegras.withArray("heartbeats").removeAll();
        String outraVersao = criarConjunto(semRegras);

        String nova = enviarJson("/api/analises/" + original + "/reprocessar", Map.of("versaoRegrasId", outraVersao))
                .statusCode(202).body("dataReferencia", equalTo("2026-09-08")).extract().path("id");
        esperar(nova, "CONCLUIDA");

        given().get("/api/analises/" + nova).then().body("totais.reconhecidos", equalTo(0));
        given().get("/api/analises/" + original).then().body("totais.reconhecidos", equalTo(261));
        assertEquals(antes.size() + 1, arquivos().size());

        given().delete("/api/analises/" + original).then().statusCode(204);
        given().get("/api/analises/" + original).then().statusCode(404);
        assertEquals(antes.size() + 1, arquivos().size());
        assertEquals(List.of("0"), textos("select count(*) from evento where analise_id = '" + original + "'"));

        given().delete("/api/analises/" + nova).then().statusCode(204);
        assertEquals(antes, arquivos());
        given().delete("/api/analises/" + nova).then().statusCode(404);
    }

    @Test
    void reprocessarExigeAVersao() {
        String id = analisar(versao, logDeExemplo());

        enviarJson("/api/analises/" + id + "/reprocessar", Map.of()).statusCode(400);
        enviarJson("/api/analises/" + id + "/reprocessar", Map.of("versaoRegrasId", UUID.randomUUID()))
                .statusCode(400);
        enviarJson("/api/analises/" + UUID.randomUUID() + "/reprocessar", Map.of("versaoRegrasId", versao))
                .statusCode(404);
    }

    private static Set<Path> arquivos() throws IOException {
        if (Files.notExists(PASTA)) {
            return Set.of();
        }
        try (Stream<Path> tudo = Files.list(PASTA)) {
            return tudo.collect(Collectors.toSet());
        }
    }

    private static byte[] gzip(String texto) throws IOException {
        return gzip(texto.getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] gzip(byte[] conteudo) throws IOException {
        ByteArrayOutputStream saida = new ByteArrayOutputStream();
        try (var compactado = new GZIPOutputStream(saida)) {
            compactado.write(conteudo);
        }
        return saida.toByteArray();
    }

    private void executar(String sql) throws SQLException {
        try (var conexao = banco.getConnection(); var comando = conexao.createStatement()) {
            comando.execute(sql);
        }
    }

    private List<String> textos(String sql) throws SQLException {
        List<String> valores = new ArrayList<>();
        try (var conexao = banco.getConnection(); var comando = conexao.createStatement();
                var linhas = comando.executeQuery(sql)) {
            while (linhas.next()) {
                valores.add(linhas.getString(1));
            }
        }
        return valores;
    }
}
