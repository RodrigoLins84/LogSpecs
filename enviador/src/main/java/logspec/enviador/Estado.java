package logspec.enviador;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;

/**
 * Cópia local do marcador, que poupa uma pergunta ao servidor. Quem vale é o do servidor: se esta cópia estiver velha
 * ou faltar, nada se perde.
 */
final class Estado {

    private final Path arquivo;
    private final Path temporario;

    Estado(Path arquivo) {
        this.arquivo = arquivo;
        this.temporario = arquivo.resolveSibling(arquivo.getFileName() + ".tmp");
    }

    /** @return nulo se não existir ou não der para entender */
    Marcador ler() throws FalhaException {
        byte[] bytes;
        try {
            bytes = Files.readAllBytes(arquivo);
        } catch (NoSuchFileException e) {
            return null;
        } catch (IOException e) {
            throw new FalhaException("Não consegui ler o estado " + arquivo + ": " + e, e);
        }
        try {
            return Json.ler(bytes).marcador();
        } catch (IOException e) {
            // O servidor sabe onde o envio parou.
            return null;
        }
    }

    /** Uma queda de energia deixa o estado antigo ou o novo, nunca um pela metade. */
    void gravar(Marcador marcador) throws FalhaException {
        try {
            try (FileChannel canal = FileChannel.open(temporario, StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
                ByteBuffer bytes = ByteBuffer.wrap(Json.marcador(marcador));
                while (bytes.hasRemaining()) {
                    canal.write(bytes);
                }
                canal.force(true);
            }
            Files.move(temporario, arquivo, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new FalhaException("Não consegui gravar o estado " + arquivo + ": " + e, e);
        }
    }

    void apagar() throws FalhaException {
        try {
            Files.deleteIfExists(arquivo);
        } catch (IOException e) {
            throw new FalhaException("Não consegui apagar o estado " + arquivo + ": " + e, e);
        }
    }
}
