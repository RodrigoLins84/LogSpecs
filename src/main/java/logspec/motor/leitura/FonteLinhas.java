package logspec.motor.leitura;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/** Arquivo de log, compactado ou não. É aberto mais de uma vez, então {@code abrir} sempre começa do início. */
@FunctionalInterface
public interface FonteLinhas {

    InputStream abrir() throws IOException;

    static FonteLinhas deArquivo(Path arquivo) {
        return () -> Files.newInputStream(arquivo);
    }
}
