package logspec.desempenho;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Roda a linha de comando em outra JVM, para medir com o heap limitado e sem o aquecimento dos outros testes. */
class DesempenhoTest {

    @TempDir
    Path pasta;

    @Test
    void quinzeMilLinhasEmMenosDe5Segundos() throws Exception {
        Path log = LogGerado.criar(pasta.resolve("15mil.log"), 15_000);

        long inicio = System.nanoTime();
        JsonNode resultado = analisar(log);
        Duration tempo = Duration.ofNanos(System.nanoTime() - inicio);

        assertEquals(15_000, resultado.at("/totais/linhas").asInt());
        assertTrue(tempo.compareTo(Duration.ofSeconds(5)) < 0, () -> "levou " + tempo);
    }

    @Test
    void umMilhaoDeLinhasCom1GbDeHeap() throws Exception {
        JsonNode resultado = analisar(LogGerado.criar(pasta.resolve("1milhao.log"), 1_000_000));

        assertEquals(1_000_000, resultado.at("/totais/linhas").asInt());
        assertEquals(50_000, resultado.at("/porRegra/excecao_java").asInt());
        assertEquals(50_000, resultado.at("/porRegra/kernel_falha").asInt());
        assertEquals(100_000, resultado.at("/totais/naoReconhecidos").asInt());
        assertEquals(1000, resultado.at("/rajadas").size());
        assertEquals(49_000, resultado.at("/cortados/rajadas").asInt());
    }

    private JsonNode analisar(Path log) throws IOException, InterruptedException {
        Path saida = pasta.resolve("saida.json");
        Path erros = pasta.resolve("erros.txt");
        Process processo = new ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-Xmx1g",
                "-cp", System.getProperty("java.class.path"), "logspec.Principal", "analisar",
                "--regras", "examples/orangepi.regras.json", "--data", "2026-12-23", log.toString())
                .redirectOutput(saida.toFile()).redirectError(erros.toFile()).start();
        try {
            assertTrue(processo.waitFor(2, TimeUnit.MINUTES), "a análise não terminou em 2 minutos");
        } finally {
            processo.destroyForcibly();
        }
        assertEquals(0, processo.exitValue(), Files.readString(erros));
        return new ObjectMapper().readTree(saida.toFile());
    }
}
