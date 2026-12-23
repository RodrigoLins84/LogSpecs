package logspec.motor.leitura;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPOutputStream;

/** Fontes de linhas em memória para os testes. */
public final class Fontes {

    private Fontes() {
    }

    public static FonteLinhas texto(String... linhas) {
        return bytes(String.join("\n", linhas).getBytes(StandardCharsets.UTF_8));
    }

    public static FonteLinhas bytes(byte[] bytes) {
        return () -> new ByteArrayInputStream(bytes);
    }

    public static byte[] gzip(String texto) {
        ByteArrayOutputStream saida = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(saida)) {
            gzip.write(texto.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return saida.toByteArray();
    }
}
