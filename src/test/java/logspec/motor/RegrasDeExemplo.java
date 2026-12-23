package logspec.motor;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import logspec.regras.LeitorRegras;

/** As regras de {@code examples/orangepi.regras.json}, prontas para uso. */
public final class RegrasDeExemplo {

    public static final Path ARQUIVO = Path.of("examples/orangepi.regras.json");

    private RegrasDeExemplo() {
    }

    public static ConjuntoRegrasCompilado compilar() {
        try {
            return ConjuntoRegrasCompilado.compilar(new LeitorRegras().ler(Files.readString(ARQUIVO)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
