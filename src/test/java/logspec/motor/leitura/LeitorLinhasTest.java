package logspec.motor.leitura;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LeitorLinhasTest {

    @Test
    void removeCoresETrocaTabulacao() throws IOException {
        assertEquals(List.of(
                new Linha(0, 1, "21:40 INFO"),
                new Linha(0, 2, "vermelho"),
                new Linha(0, 3, "\tat a.b.C"),
                new Linha(0, 4, "#033 solto")),
                ler(Fontes.texto("#033[0m#033[0m21:40 INFO", "\u001B[1;31mvermelho\u001B[m", "#011at a.b.C", "#033 solto")));
    }

    @Test
    void trocaOCaractereNulo() throws IOException {
        assertEquals(List.of(new Linha(0, 1, "a\uFFFD\uFFFDb")), ler(Fontes.texto("a\0\0b")));
    }

    @Test
    void ignoraLinhasEmBrancoSemPerderANumeracao() throws IOException {
        assertEquals(List.of(new Linha(0, 2, "a"), new Linha(0, 6, "b")),
                ler(Fontes.texto("", "a", "   ", "#033[0m", "#011", "b", "")));
    }

    @Test
    void soQuebraDeLinhaSeparaLinhas() throws IOException {
        assertEquals(List.of(new Linha(0, 1, "a"), new Linha(0, 2, "b\rc\u2028d"), new Linha(0, 3, "e")),
                ler(Fontes.texto("a\r", "b\rc\u2028d\r", "e")));
    }

    @Test
    void trocaBytesInvalidosEDescartaOBom() throws IOException {
        byte[] bytes = "\uFEFFa?b ação".getBytes(StandardCharsets.UTF_8);
        bytes[4] = (byte) 0xFF;

        assertEquals(List.of(new Linha(0, 1, "a\uFFFDb ação")), ler(Fontes.bytes(bytes)));
    }

    @Test
    void leVariosArquivosEmSequenciaInclusiveGzip() throws IOException {
        ByteArrayOutputStream concatenado = new ByteArrayOutputStream();
        concatenado.write(Fontes.gzip("c\n"));
        concatenado.write(Fontes.gzip("d\n"));

        assertEquals(List.of(
                new Linha(0, 1, "a"), new Linha(0, 2, "b"),
                new Linha(1, 1, "c"), new Linha(1, 2, "d"),
                new Linha(3, 1, "e")),
                ler(Fontes.texto("a", "b"), Fontes.bytes(concatenado.toByteArray()), Fontes.texto(""), Fontes.texto("e")));
    }

    @Test
    void leLinhaMaiorQueOBloco() throws IOException {
        String enorme = "é".repeat(200_000);

        assertEquals(List.of(new Linha(0, 1, enorme), new Linha(0, 2, "fim")), ler(Fontes.texto(enorme, "fim")));
    }

    @Test
    void gzipCortadoFalhaEmVezDeTerminarEmSilencio() {
        byte[] inteiro = Fontes.gzip("linha\n".repeat(1000));

        assertThrows(IOException.class, () -> ler(Fontes.bytes(Arrays.copyOf(inteiro, inteiro.length / 2))));
    }

    @Test
    void leArquivoDoDisco(@TempDir Path pasta) throws IOException {
        Path arquivo = pasta.resolve("syslog.1");
        Files.write(arquivo, Fontes.gzip("a\nb\n"));

        assertEquals(List.of(new Linha(0, 1, "a"), new Linha(0, 2, "b")), ler(FonteLinhas.deArquivo(arquivo)));
    }

    private static List<Linha> ler(FonteLinhas... fontes) throws IOException {
        List<Linha> linhas = new ArrayList<>();
        LeitorLinhas.ler(List.of(fontes), linhas::add);
        return linhas;
    }

    @Test
    void originaisVemSemLimpezaComONumeroCerto() throws IOException {
        String log = "a\r\n\n\u001B[31mção#011\u001B[m\nd\n";

        assertEquals(Map.of(1L, "a", 3L, "\u001B[31mção#011\u001B[m"),
                LeitorLinhas.originais(Fontes.texto(log), List.of(3L, 1L, 99L)));
        assertEquals(Map.of(4L, "d"), LeitorLinhas.originais(Fontes.bytes(Fontes.gzip(log)), List.of(4L)));
        assertEquals(Map.of(), LeitorLinhas.originais(Fontes.texto(log), List.of()));
    }
}
