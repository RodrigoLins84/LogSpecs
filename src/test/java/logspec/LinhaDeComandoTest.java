package logspec;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Sem {@code @QuarkusTest}: nada aqui pode precisar do banco. */
class LinhaDeComandoTest {

    private static final String REGRAS = "examples/orangepi.regras.json";
    private static final String LOG = "examples/syslog-orangepi.log";

    private final ByteArrayOutputStream saida = new ByteArrayOutputStream();
    private final ByteArrayOutputStream erros = new ByteArrayOutputStream();

    @TempDir
    Path pasta;

    @Test
    void escreveOJsonEsperado() throws IOException {
        assertEquals(0, executar("--regras", REGRAS, "--data", "2026-09-08", LOG));

        ObjectMapper mapper = new ObjectMapper();
        assertEquals(mapper.readTree(Path.of("examples/syslog-orangepi.esperado.json").toFile()),
                mapper.readTree(texto(saida)));
        assertEquals("", texto(erros));
    }

    @Test
    void escreveOTexto() {
        assertEquals(0, executar(LOG, "--texto", "--data", "2026-09-08", "--regras", REGRAS));

        assertTrue(texto(saida).startsWith("Linhas: 275; eventos: 263"), texto(saida));
    }

    @Test
    void semDataValeAModificacaoDoUltimoArquivo() throws IOException {
        Path log = Files.writeString(pasta.resolve("a.log"), "Sep  7 10:00:00 h outro: a\n");
        Files.setLastModifiedTime(log, FileTime.from(Instant.parse("2020-10-01T12:00:00Z")));

        assertEquals(0, executar("--regras", REGRAS, log.toString()));

        assertTrue(texto(saida).contains("2020-09-07T10:00:00"), texto(saida));
    }

    @Test
    void regrasInvalidasMostramOsProblemas() throws IOException {
        Path regras = Files.writeString(pasta.resolve("r.json"), "{\"versao\":\"1.0\",\"nome\":\"x\"}");

        assertEquals(1, executar("--regras", regras.toString(), LOG));

        assertTrue(texto(erros).contains("Erro nas regras") && texto(erros).contains("(SCHEMA)"), texto(erros));
        assertEquals("", texto(saida));
    }

    @Test
    void usoIncorretoExplicaOProblema() {
        assertUsoIncorreto("Falta --regras", LOG);
        assertUsoIncorreto("Falta o arquivo de log", "--regras", REGRAS);
        assertUsoIncorreto("Falta o valor de --regras", LOG, "--regras");
        assertUsoIncorreto("Data inválida: 08/09/2026", "--regras", REGRAS, "--data", "08/09/2026", LOG);
        assertUsoIncorreto("Opção desconhecida: --xml", "--regras", REGRAS, "--xml", LOG);
        assertUsoIncorreto("Não é um arquivo que possa ser lido: nada.log", "--regras", REGRAS, "nada.log");
    }

    private void assertUsoIncorreto(String mensagem, String... argumentos) {
        erros.reset();
        assertEquals(2, executar(argumentos));
        assertTrue(texto(erros).startsWith(mensagem) && texto(erros).contains("Uso: "), texto(erros));
    }

    private int executar(String... argumentos) {
        return new LinhaDeComando(new PrintStream(saida, true, StandardCharsets.UTF_8),
                new PrintStream(erros, true, StandardCharsets.UTF_8)).analisar(List.of(argumentos));
    }

    private static String texto(ByteArrayOutputStream bytes) {
        return bytes.toString(StandardCharsets.UTF_8);
    }
}
