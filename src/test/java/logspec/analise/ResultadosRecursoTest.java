package logspec.analise;

import static io.restassured.RestAssured.given;
import static logspec.Api.JSON;
import static logspec.Api.analisar;
import static logspec.Api.criarConjunto;
import static logspec.Api.logDeExemplo;
import static logspec.Api.regras;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.oneOf;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ValidatableResponse;
import jakarta.inject.Inject;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import javax.sql.DataSource;
import logspec.BancoDeTeste;
import logspec.relatorio.RelatorioCompacto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

@QuarkusTest
@WithTestResource(BancoDeTeste.class)
class ResultadosRecursoTest {

    private static String versao;
    private static String exemplo;

    @Inject
    DataSource banco;
    @Inject
    ObjectMapper mapper;

    @BeforeEach
    void analisarExemplo() {
        if (exemplo == null) {
            versao = criarConjunto(regras());
            exemplo = analisar(versao, logDeExemplo());
        }
    }

    /** O critério principal do sprint: do envio ao relatório. */
    @Test
    void relatorioDoExemploEhOEsperado() throws Exception {
        String recebido = consultar("/relatorio").contentType("application/json").extract().asString();

        JsonNode esperado = JSON.readTree(Files.readString(Path.of("examples/syslog-orangepi.esperado.json")));
        assertEquals(esperado, JSON.readTree(recebido));
        // A ordem das distribuições tem significado, e o assertEquals acima não olha a ordem.
        assertTrue(recebido.indexOf("\"48\"") < recebido.indexOf("\"49\""), recebido);
    }

    @Test
    void formatoDescritoNoOpenApiEhODoRelatorio() throws Exception {
        String recebido = consultar("/relatorio").extract().asString();

        assertEquals(JSON.readTree(recebido),
                JSON.readTree(mapper.writeValueAsString(mapper.readValue(recebido, RelatorioCompacto.class))));
    }

    @Test
    void relatorioEmTexto() {
        consultar("/relatorio?formato=texto").contentType(startsWith("text/plain"))
                .body(containsString("Falhas críticas:"));
        given().get(endereco("/relatorio?formato=xml")).then().statusCode(400);
    }

    @Test
    void paginasCobremTodosOsEventosSemRepetir() {
        Set<Integer> ids = new HashSet<>();
        for (int pagina = 0; pagina < 3; pagina++) {
            ids.addAll(consultar("/eventos?tamanho=100&pagina=" + pagina)
                    .body("total", equalTo(263)).body("itens", hasSize(pagina == 2 ? 63 : 100))
                    .extract().jsonPath().getList("itens.id", Integer.class));
        }
        assertEquals(263, ids.size());
        consultar("/eventos?pagina=2147483647&tamanho=200").body("total", equalTo(263)).body("itens", hasSize(0));
    }

    @Test
    void linhasOriginaisParaTestarRegras() {
        String[] log = new String(logDeExemplo(), StandardCharsets.UTF_8).split("\n");
        consultar("/linhas?naoReconhecidos=true").body("linhas", contains(log[190], log[274]))
                .body("eventos", equalTo(2)).body("total", equalTo(2));
        // O stack trace, sem a linha do CRON que está no meio dele.
        consultar("/linhas?texto=java.net.ConnectException").body("linhas", hasSize(7))
                .body("linhas[0]", equalTo(log[105])).body("total", equalTo(1));
        consultar("/linhas?texto=nada disso").body("linhas", hasSize(0)).body("total", equalTo(0));
        given().get("/api/analises/" + UUID.randomUUID() + "/linhas").then().statusCode(404);

        String cor = "Sep  7 21:40:01 h p: \u001B[31mação\u001B[m";
        String longo = analisar(versao, (cor + "\n").repeat(600).getBytes(StandardCharsets.UTF_8));
        given().get("/api/analises/" + longo + "/linhas").then().statusCode(200)
                .body("linhas", hasSize(500)).body("linhas", everyItem(equalTo(cor)))
                .body("eventos", equalTo(500)).body("total", equalTo(600));
    }

    @Test
    void comparaComOutraAnaliseDosMesmosArquivos() {
        var semKernel = regras();
        semKernel.withArray("regras").removeIf(r -> r.get("id").asText().equals("link_caiu"));
        String anterior = analisar(criarConjunto(semKernel), logDeExemplo());
        int caidas = JSON.valueToTree(consultar("/relatorio").extract().path("porRegra")).get("link_caiu").asInt();

        consultar("/comparacao?com=" + anterior).body("antes", equalTo(2 + caidas)).body("depois", equalTo(2))
                .body("sairam.eventos", contains(caidas)).body("sairam[0].processo", equalTo("kernel"))
                .body("totalSairam", equalTo(1)).body("entraram", hasSize(0)).body("totalEntraram", equalTo(0));
        given().get("/api/analises/" + anterior + "/comparacao?com=" + exemplo).then().statusCode(200)
                .body("sairam", hasSize(0)).body("entraram.eventos", contains(caidas));

        String outroLog = analisar(versao, "Sep  7 21:40:01 h p: a".getBytes(StandardCharsets.UTF_8));
        given().get(endereco("/comparacao?com=" + outroLog)).then().statusCode(422);
        given().get(endereco("/comparacao")).then().statusCode(400);
        given().get(endereco("/comparacao?com=" + UUID.randomUUID())).then().statusCode(404);
    }

    @Test
    void cadaFiltro() {
        total("severidade=CRITICO", 1);
        total("severidade=CRITICO&severidade=ERRO", 6).body("itens.severidade", everyItem(is(oneOf("CRITICO", "ERRO"))));
        total("regra=gpio_leitura", 134).body("itens.regra", everyItem(equalTo("gpio_leitura")));
        total("processo=sshd", 1);
        total("categoria=NAO_RECONHECIDO", 2);
        total("naoReconhecidos=true", 2).body("itens.linha", contains(191, 275));
        total("naoReconhecidos=false", 263);
        total("de=2026-09-07T22:09:59", 1);
        total("ate=2026-09-07T21:40:00", 0);
        total("texto=FAILED PASSWORD", 1).body("itens[0].repeticoes", equalTo(3));
        // Texto que só está em outra linha do grupo, e não na primeira.
        total("texto=java.net.ConnectException", 1).body("itens[0].linha", equalTo(106));
    }

    @Test
    void filtrosEmConjunto() {
        String periodo = "de=2026-09-07T21:45:03&ate=2026-09-07T21:45:05";
        total(periodo + "&severidade=ERRO&regra=link_caiu&processo=kernel&texto=eth0", 4)
                .body("itens.campos.interface", everyItem(equalTo("eth0")));
        total(periodo + "&severidade=ERRO&regra=link_caiu&processo=kernel&texto=eth1", 0);
        total("naoReconhecidos=true&severidade=AVISO&texto=dhcp4", 1);
        total("naoReconhecidos=true&regra=link_caiu", 0);
        total("severidade=ERRO&tamanho=2&pagina=2", 5).body("itens", hasSize(1));
    }

    @Test
    void filtroDeTextoNaoTemCuringasNemViraSql() {
        String id = analisar(versao, """
                Sep  7 10:00:00 h p: uso 100% do disco_a
                Sep  7 10:00:01 h p: uso 1000 do discoXa
                Sep  7 10:00:02 h p: barra \\ e '); drop table evento; --
                """.getBytes(StandardCharsets.UTF_8));

        for (String trecho : List.of("100%", "disco_a", "\\", "'); drop table evento; --")) {
            given().queryParam("texto", trecho).get("/api/analises/" + id + "/eventos").then().statusCode(200)
                    .body("total", equalTo(1));
        }
    }

    @Test
    void filtroInvalidoNaoEhIgnorado() {
        for (String filtro : List.of("severidade=GRAVE", "de=ontem", "ate=2026-09-07", "pagina=-1", "tamanho=0",
                "tamanho=201", "pagina=x", "naoReconhecidos=sim", "texto=a%00b")) {
            given().urlEncodingEnabled(false).get(endereco("/eventos?" + filtro)).then().statusCode(400)
                    .contentType("application/problem+json");
        }
    }

    @Test
    void naoReconhecidosFicamJuntosQuandoSoOsNumerosMudam() {
        String id = analisar(versao, """
                Sep  7 10:00:00 h ntpd[1]: porta 80 fechada
                Sep  7 10:00:01 h ntpd[1]: erro: disco 1 cheio
                Sep  7 10:00:02 h ntpd[2]: porta 8080 fechada
                Sep  7 10:00:03 h ntpd[2]: message repeated 3 times: [ porta 22 fechada]
                Sep  7 10:00:04 h outro: porta 80 fechada
                """.getBytes(StandardCharsets.UTF_8));
        String endereco = "/api/analises/" + id + "/nao-reconhecidos";

        int exemplo = given().get(endereco).then().statusCode(200)
                .body("total", equalTo(3))
                .body("itens.mensagem", contains("porta # fechada", "erro: disco # cheio", "porta # fechada"))
                .body("itens.processo", contains("ntpd", "ntpd", "outro"))
                .body("itens.eventos", contains(3, 1, 1))
                .body("itens.ocorrencias", contains(5, 1, 1))
                .body("itens[0].primeira", equalTo("2026-09-07T10:00:00"))
                .body("itens[0].ultima", equalTo("2026-09-07T10:00:03"))
                .extract().path("itens[0].exemploId");
        given().get("/api/analises/" + id + "/eventos/" + exemplo).then().body("evento.linha", equalTo(1));
        given().get(endereco + "?tamanho=2&pagina=1").then().body("itens", hasSize(1)).body("total", equalTo(3));
        given().get(endereco + "?tamanho=2&pagina=9").then().body("itens", hasSize(0)).body("total", equalTo(3));
        given().get(endereco + "?tamanho=201").then().statusCode(400);
    }

    @Test
    void naoReconhecidosTrazemASeveridadeMaisGrave() {
        String id = analisar(versao, """
                Sep  7 10:00:00 h NetworkManager[1]: <info>  [1.1] sinal 10
                Sep  7 10:00:01 h NetworkManager[1]: <warn>  [1.2] sinal 20
                Sep  7 10:00:02 h NetworkManager[1]: <info>  [1.3] sinal 30
                """.getBytes(StandardCharsets.UTF_8));
        given().get("/api/analises/" + id + "/nao-reconhecidos").then()
                .body("itens.mensagem", contains("sinal #")).body("itens.severidade", contains("AVISO"));
    }

    @Test
    void naoReconhecidosDoExemplo() {
        consultar("/nao-reconhecidos").body("total", equalTo(2))
                .body("itens.processo", contains("sshd", "NetworkManager"))
                .body("itens.severidade", contains("INFO", "AVISO"))
                .body("itens[0].ocorrencias", equalTo(3));
    }

    @Test
    void detalheTrazTodasAsLinhasDoGrupo() {
        int id = consultar("/eventos?regra=excecao_java").extract().path("itens[0].id");

        consultar("/eventos/" + id)
                .body("evento.quantidadeLinhas", equalTo(7)).body("evento.cabecalhoInterno", equalTo("jboss"))
                .body("evento.campos.causa", equalTo("java.net.ConnectException"))
                .body("linhas.numero", contains(106, 107, 108, 110, 111, 112, 113))
                .body("linhas[0].texto", containsString("java.lang.IllegalStateException"))
                .body("linhas[1].texto", containsString("at "));
        given().get(endereco("/eventos/999999999")).then().statusCode(404);
        String outra = analisar(versao, "Sep  7 10:00:00 h p: a\n".getBytes(StandardCharsets.UTF_8));
        given().get("/api/analises/" + outra + "/eventos/" + id).then().statusCode(404);
    }

    @Test
    void linhasSemCabecalhoFicamNoTextoDoEventoAnterior() {
        String id = analisar(versao, "Sep  7 10:00:00 h p: um\n\nsolta\0\n".getBytes(StandardCharsets.UTF_8));
        int evento = given().get("/api/analises/" + id + "/eventos").then().extract().path("itens[0].id");

        given().get("/api/analises/" + id + "/eventos/" + evento).then().statusCode(200)
                .body("linhas.numero", contains(1, 3)).body("linhas.texto", contains("um", "solta\uFFFD"));
    }

    @Test
    void heartbeatsTrazemSeriesEFalhas() {
        String gpio = "heartbeats.find { it.id == 'hb_gpio' }";
        consultar("/heartbeats")
                .body("inicioLog", equalTo("2026-09-07T21:40:01")).body("falhasCortadas", equalTo(0))
                .body(gpio + ".series", hasSize(1))
                .body(gpio + ".series[0].chave.host", equalTo("orangepipcplus"))
                .body(gpio + ".series[0].chave.pino", equalTo("13"))
                .body(gpio + ".series[0].ocorrencias", equalTo(134))
                .body(gpio + ".series[0].ultima", equalTo("2026-09-07T22:04:58"))
                .body(gpio + ".falhas", hasSize(1))
                .body(gpio + ".falhas[0].tipo", equalTo("nao_voltou"))
                .body(gpio + ".falhas[0].segundos", equalTo(301))
                .body(gpio + ".falhas[0].ocorrenciasPerdidas", equalTo(26));
    }

    @Test
    void heartbeatQueNuncaOcorreuApareceSemSeries() {
        String id = analisar(versao, """
                Sep  7 10:00:00 h p: a
                Sep  7 11:00:00 h p: b
                """.getBytes(StandardCharsets.UTF_8));

        given().get("/api/analises/" + id + "/heartbeats").then().statusCode(200)
                .body("heartbeats[0].series", hasSize(0)).body("heartbeats[0].falhas[0].tipo", equalTo("nunca_ocorreu"));
    }

    @Test
    void analiseNaoConcluidaNaoPareceVazia() throws Exception {
        String id = analisar(versao, logDeExemplo());
        try (var conexao = banco.getConnection(); var comando = conexao.createStatement()) {
            comando.execute("update analise set situacao = 'FALHOU' where id = '" + id + "'");
        }
        for (String consulta : List.of("/eventos", "/nao-reconhecidos", "/relatorio", "/heartbeats")) {
            given().get("/api/analises/" + id + consulta).then().statusCode(409);
            given().get("/api/analises/" + UUID.randomUUID() + consulta).then().statusCode(404);
        }
    }

    private static ValidatableResponse total(String filtro, int esperado) {
        return consultar("/eventos?" + filtro + (filtro.contains("tamanho=") ? "" : "&tamanho=200")).body("total", equalTo(esperado));
    }

    private static ValidatableResponse consultar(String caminho) {
        return given().get(endereco(caminho)).then().statusCode(200);
    }

    private static String endereco(String caminho) {
        return "/api/analises/" + exemplo + caminho;
    }
}
