package logspec.enviador;

import java.io.Closeable;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipException;

/**
 * Um arquivo aberto uma vez só. Conferir a identidade e ler do mesmo arquivo aberto é o que garante que uma rotação no
 * meio do caminho não troque um pelo outro.
 */
final class ArquivoAberto implements Closeable {

    private static final int BLOCO = 64 * 1024;
    private static final int BLOCO_COMPACTADO = 1024;

    private final FileChannel canal;
    private final boolean compactado;
    private boolean estragado;

    private ArquivoAberto(FileChannel canal, boolean compactado) {
        this.canal = canal;
        this.compactado = compactado;
    }

    static ArquivoAberto abrir(Path caminho) throws IOException {
        FileChannel canal = FileChannel.open(caminho, StandardOpenOption.READ);
        try {
            // Pelos primeiros bytes, porque o nome pode enganar.
            ByteBuffer inicio = ByteBuffer.allocate(2);
            canal.read(inicio, 0);
            boolean gzip = (inicio.get(0) & 0xFF) == 0x1F && (inicio.get(1) & 0xFF) == 0x8B;
            return new ArquivoAberto(canal, gzip);
        } catch (IOException e) {
            canal.close();
            throw e;
        }
    }

    static boolean ehEstrago(IOException erro) {
        return erro instanceof ZipException || erro instanceof EOFException;
    }

    boolean compactado() {
        return compactado;
    }

    /** @return se a leitura da identidade parou em um erro do {@code .gz} */
    boolean estragado() {
        return estragado;
    }

    /** @return do conteúdo descompactado, até onde der para ler */
    long tamanho() throws IOException {
        if (!compactado) {
            return canal.size();
        }
        long tamanho = 0;
        try {
            InputStream conteudo = doInicio();
            byte[] bloco = new byte[BLOCO_COMPACTADO];
            for (int lidos = conteudo.read(bloco); lidos > 0; lidos = conteudo.read(bloco)) {
                tamanho += lidos;
            }
        } catch (IOException e) {
            if (!ehEstrago(e)) {
                throw e;
            }
        }
        return tamanho;
    }

    /**
     * @param encerrado se nada mais será escrito: uma primeira linha sem {@code \n} já está completa
     * @return SHA-256 da primeira linha, em hexadecimal, ou nulo se ela ainda não existir ou estiver pela metade
     */
    String identidade(boolean encerrado) throws IOException {
        MessageDigest resumo = sha256();
        byte[] bloco = new byte[compactado ? BLOCO_COMPACTADO : BLOCO];
        long lidosAoTodo = 0;
        try {
            InputStream conteudo = doInicio();
            int lidos;
            while ((lidos = conteudo.read(bloco)) > 0) {
                for (int i = 0; i < lidos; i++) {
                    if (bloco[i] == '\n') {
                        resumo.update(bloco, 0, i);
                        return hexadecimal(resumo.digest());
                    }
                }
                resumo.update(bloco, 0, lidos);
                lidosAoTodo += lidos;
            }
        } catch (IOException e) {
            if (!compactado || !ehEstrago(e)) {
                throw e;
            }
            estragado = true;
        }
        return encerrado && lidosAoTodo > 0 ? hexadecimal(resumo.digest()) : null;
    }

    /** @return nulo se o conteúdo acabar antes da posição */
    LeitorDeLinhas ler(long posicao, boolean encerrado) throws IOException {
        if (!compactado) {
            if (canal.size() < posicao) {
                return null;
            }
            canal.position(posicao);
            return new LeitorDeLinhas(Channels.newInputStream(canal), posicao, false, encerrado);
        }
        try {
            InputStream conteudo = doInicio();
            byte[] bloco = new byte[BLOCO_COMPACTADO];
            long falta = posicao;
            while (falta > 0) {
                int lidos = conteudo.read(bloco, 0, (int) Math.min(bloco.length, falta));
                if (lidos <= 0) {
                    return null;
                }
                falta -= lidos;
            }
            return new LeitorDeLinhas(conteudo, posicao, true, encerrado);
        } catch (IOException e) {
            if (!ehEstrago(e)) {
                throw e;
            }
            return null;
        }
    }

    @Override
    public void close() throws IOException {
        canal.close();
    }

    private InputStream doInicio() throws IOException {
        canal.position(0);
        InputStream bytes = Channels.newInputStream(canal);
        return compactado ? new GZIPInputStream(bytes, BLOCO) : bytes;
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String hexadecimal(byte[] bytes) {
        StringBuilder texto = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            texto.append(String.format("%02x", b & 0xFF));
        }
        return texto.toString();
    }
}
