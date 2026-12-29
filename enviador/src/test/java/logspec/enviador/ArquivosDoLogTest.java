package logspec.enviador;

import static java.util.stream.Collectors.joining;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ArquivosDoLogTest {

    @TempDir
    Path pasta;

    private final ByteArrayOutputStream avisos = new ByteArrayOutputStream();

    @Test
    void ordemPeloNumero() throws Exception {
        criar("syslog", "syslog.1", "syslog.2.gz", "syslog.10.gz", "syslog.9.gz", "syslog.old", "syslog2", "outro.1",
                "syslog.1.offset");
        assertEquals(List.of("syslog.10.gz", "syslog.9.gz", "syslog.2.gz", "syslog.1", "syslog"), nomes());
        assertEquals("", avisos.toString(StandardCharsets.UTF_8));
    }

    @Test
    void ordemPelaData() throws Exception {
        criar("syslog", "syslog-20261229", "syslog-20261231.gz", "syslog-20270101", "syslog-20261230-14");
        assertEquals(List.of("syslog-20261229", "syslog-20261230-14", "syslog-20261231.gz", "syslog-20270101",
                "syslog"), nomes());
    }

    @Test
    void aMesmaPrimeiraLinhaEhOMesmoLog() throws Exception {
        criar("syslog");
        String conteudo = "igual\n" + new java.util.Random(1).ints(5000).mapToObj(i -> i + "\n").collect(joining());
        Arquivos.gravar(pasta.resolve("syslog.2"), conteudo);
        Arquivos.gravar(pasta.resolve("syslog.2.gz"), conteudo);
        assertEquals(List.of("syslog.2", "syslog"), nomes());
        assertEquals("", avisos.toString(StandardCharsets.UTF_8));

        // O logrotate ainda está compactando.
        Arquivos.cortar(pasta.resolve("syslog.2.gz"), 0.7);
        assertEquals(List.of("syslog.2", "syslog"), nomes());
        assertTrue(avisos.toString(StandardCharsets.UTF_8).contains("Só " + pasta.resolve("syslog.2") + " é"),
                avisos.toString(StandardCharsets.UTF_8));
    }

    @Test
    void vaziosFicamDeForaEOutraCompressaoAvisa() throws Exception {
        criar("syslog.1");
        Arquivos.gravar(pasta.resolve("syslog"), "");
        Arquivos.gravar(pasta.resolve("syslog.2.gz"), "");
        Files.write(pasta.resolve("syslog.3.xz"), new byte[] {1});
        assertEquals(List.of("syslog.1"), nomes());
        String texto = avisos.toString(StandardCharsets.UTF_8);
        assertTrue(texto.contains("syslog.3.xz"), texto);
        assertEquals(1, texto.lines().count());
    }

    @Test
    void trocadoDepoisDaEscolha() throws Exception {
        criar("syslog", "syslog.1");
        var escolhido = arquivos().todos().getLast();
        Files.move(pasta.resolve("syslog"), pasta.resolve("syslog.0"));
        assertThrows(java.nio.file.NoSuchFileException.class, () -> escolhido.ler(0));
        Arquivos.gravar(pasta.resolve("syslog"), "novo\n");
        assertThrows(ArquivosDoLog.RotacaoException.class, () -> escolhido.ler(0));
    }

    private void criar(String... nomes) throws IOException {
        for (String nome : nomes) {
            Arquivos.gravar(pasta.resolve(nome), nome + "\n");
        }
    }

    private ArquivosDoLog arquivos() {
        PrintStream texto = new PrintStream(avisos, true, StandardCharsets.UTF_8);
        return new ArquivosDoLog(pasta.resolve("syslog"), null, new Relato(texto, texto));
    }

    private List<String> nomes() throws Exception {
        return arquivos().todos().stream().map(a -> a.caminho().getFileName().toString()).toList();
    }
}
