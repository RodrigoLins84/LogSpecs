package logspec.enviador;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.zip.GZIPOutputStream;

/** Arquivos de log montados nos testes. */
final class Arquivos {

    private Arquivos() {
    }

    static byte[] gzip(byte[] conteudo) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var saida = new GZIPOutputStream(bytes)) {
            saida.write(conteudo);
        }
        return bytes.toByteArray();
    }

    static void gravar(Path arquivo, String conteudo) throws IOException {
        byte[] bytes = conteudo.getBytes(StandardCharsets.UTF_8);
        Files.write(arquivo, arquivo.toString().endsWith(".gz") ? gzip(bytes) : bytes);
    }

    /** Como o que sobra de um disco cheio ou de uma queda de energia: falta o fim. */
    static void cortar(Path arquivo, double parte) throws IOException {
        byte[] bytes = Files.readAllBytes(arquivo);
        Files.write(arquivo, Arrays.copyOf(bytes, (int) (bytes.length * parte)));
    }
}
