package logspec.enviador;

import java.io.Closeable;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * Impede duas execuções ao mesmo tempo para o mesmo log. É uma trava do sistema operacional: solta sozinha se o
 * processo morrer. O arquivo dela fica no disco de propósito, porque apagá-lo deixaria duas execuções travarem
 * arquivos diferentes com o mesmo nome.
 */
final class Trava implements Closeable {

    private final FileChannel canal;

    private Trava(FileChannel canal) {
        this.canal = canal;
    }

    /** @return nulo se outra execução estiver com ela */
    static Trava pegar(Path estado) throws FalhaException {
        Path arquivo = estado.resolveSibling(estado.getFileName() + ".trava");
        try {
            FileChannel canal = FileChannel.open(arquivo, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            FileLock trava = tentar(canal);
            if (trava == null) {
                canal.close();
                return null;
            }
            return new Trava(canal);
        } catch (IOException e) {
            throw new FalhaException("Não consegui criar a trava " + arquivo
                    + ". A pasta existe e este usuário pode escrever nela? " + e, e);
        }
    }

    private static FileLock tentar(FileChannel canal) throws IOException {
        try {
            return canal.tryLock();
        } catch (OverlappingFileLockException e) {
            return null;
        }
    }

    @Override
    public void close() throws IOException {
        canal.close();
    }
}
