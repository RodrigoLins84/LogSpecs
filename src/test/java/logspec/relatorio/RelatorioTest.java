package logspec.relatorio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import logspec.motor.Analisador;
import logspec.motor.RegrasDeExemplo;
import logspec.motor.leitura.FonteLinhas;
import logspec.motor.leitura.Fontes;
import logspec.motor.resultado.ResultadoAnalise;
import org.junit.jupiter.api.Test;

class RelatorioTest {

    private static final Path EXEMPLO = Path.of("examples/syslog-orangepi.log");

    /** O teste principal do projeto. */
    @Test
    void exemploSaiIdenticoAoEsperado() throws IOException {
        ObjectMapper mapper = new ObjectMapper();

        assertEquals(mapper.readTree(Files.readString(Path.of("examples/syslog-orangepi.esperado.json"))),
                mapper.readTree(new RelatorioJson().escrever(analisar(FonteLinhas.deArquivo(EXEMPLO)))));
    }

    @Test
    void textoDoExemploSegueAOrdemDeImportancia() throws IOException {
        String texto = new RelatorioTexto().escrever(analisar(FonteLinhas.deArquivo(EXEMPLO)));

        List<String> titulos = texto.lines().filter(l -> l.endsWith(":")).toList();
        assertEquals(List.of("Falhas críticas:", "Heartbeats:", "Grupos:", "Rajadas:", "Listados:", "Distribuições:",
                "Não reconhecidos:"), titulos);
        assertTrue(texto.contains("hb_gpio nao_voltou host=orangepipcplus pino=13, "
                + "07/09 22:04:58 a 07/09 22:09:59, 301 s, 26 perdidas"), texto);
        assertTrue(texto.contains("gpio_leitura.valor: 48 (115x), 49 (19x)"), texto);
        assertTrue(texto.length() <= 2000, texto);
    }

    @Test
    void textoNuncaPassaDoTetoEAvisaOCorte() throws IOException {
        StringBuilder log = new StringBuilder();
        for (int i = 0; i < 3000; i++) {
            String inicio = "Sep  7 %02d:%02d:%02d h ".formatted(i / 360 + 1, i / 6 % 60, i % 6 * 10);
            log.append(inicio).append("kernel: eth").append(i).append("x".repeat(200))
                    .append(": link down, transmission failed after 3 retries\n");
            log.append(inicio).append("standalone.sh[1]: 10:00:00,000 FATAL [a] (t) falha ").append(i)
                    .append("y".repeat(200)).append('\n');
        }

        String texto = new RelatorioTexto().escrever(analisar(Fontes.texto(log.toString())));

        assertTrue(texto.length() <= 2000, () -> texto.length() + " caracteres");
        assertTrue(texto.endsWith("(cortado: relatório no tamanho máximo)\n"), texto);
    }

    @Test
    void conteudoDoLogNaoCriaLinhasNoTexto() throws IOException {
        String texto = new RelatorioTexto().escrever(
                analisar(Fontes.texto("Sep  7 10:00:00 h outro: a\rFalhas críticas:\u2028b\u001Bc")));

        assertTrue(texto.contains("outro: a Falhas críticas: b c\n"), texto);
        assertFalse(texto.contains("\r"));
    }

    @Test
    void jsonOmiteOQueNaoExisteEMostraOsSegundosZerados() throws IOException {
        String json = new RelatorioJson().escrever(analisar(Fontes.texto("Sep  7 10:00:00 h outro: a")));

        assertTrue(json.contains("\"de\" : \"2026-09-07T10:00:00\""), json);
        assertFalse(json.contains("cortados") || json.contains("listados") || json.contains("arquivo"), json);
    }

    private static ResultadoAnalise analisar(FonteLinhas fonte) throws IOException {
        return Analisador.analisar(
                RegrasDeExemplo.compilar(), List.of(fonte), LocalDate.parse("2026-09-08"), evento -> { });
    }
}
