package logspec.analise;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.io.EOFException;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import java.util.zip.ZipException;
import logspec.erros.ErroApi;
import logspec.motor.leitura.LeitorLinhas;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/** Arquivos enviados, em uma pasta só e com nomes sorteados. O nome original nunca vira caminho. */
@ApplicationScoped
public class ArmazemArquivos {

    /** @param descompactado limite do conteúdo de um {@code .gz} */
    record Limites(long arquivo, long descompactado, int linha) {
    }

    private static final int MEGA = 1024 * 1024;
    static final Limites PADRAO = new Limites(200L * MEGA, 2000L * MEGA, MEGA);

    private final Path pasta;
    private final Limites limites;

    @Inject
    ArmazemArquivos(@ConfigProperty(name = "logspec.arquivos") Path pasta) {
        this(pasta, PADRAO);
    }

    ArmazemArquivos(Path pasta, Limites limites) {
        this.pasta = pasta;
        this.limites = limites;
    }

    /** @param caminho nome no disco, para {@link #abrir} e {@link #apagar} */
    public record Guardado(String caminho, String sha256, long tamanho) {
    }

    /**
     * Confere o arquivo e o traz para a pasta. O conteúdo de um {@code .gz} é contado durante a leitura e nunca vai
     * para o disco.
     *
     * @param nome só para as mensagens de erro
     */
    Guardado guardar(Path enviado, String nome) throws IOException {
        long tamanho = Files.size(enviado);
        if (tamanho > limites.arquivo()) {
            throw ErroApi.grandeDemais("O arquivo \"" + nome + "\" passa de " + mega(limites.arquivo()));
        }
        String sha256 = conferir(enviado, nome);
        String caminho = UUID.randomUUID().toString();
        Files.createDirectories(pasta);
        Files.move(enviado, pasta.resolve(caminho));
        return new Guardado(caminho, sha256, tamanho);
    }

    InputStream abrir(String caminho) throws IOException {
        return Files.newInputStream(resolver(caminho));
    }

    void apagar(String caminho) throws IOException {
        Files.deleteIfExists(resolver(caminho));
    }

    /** O caminho vem do banco, mas só um UUID é aceito. */
    private Path resolver(String caminho) {
        return pasta.resolve(UUID.fromString(caminho).toString());
    }

    private String conferir(Path enviado, String nome) throws IOException {
        MessageDigest sha256 = sha256();
        try (InputStream bytes = new DigestInputStream(Files.newInputStream(enviado), sha256)) {
            // O GZIPInputStream fecharia a entrada antes de os últimos bytes passarem pelo SHA-256.
            contar(LeitorLinhas.descompactar(new SemFechar(bytes)), nome);
            bytes.transferTo(OutputStream.nullOutputStream());
        } catch (ZipException | EOFException e) {
            throw ErroApi.pedidoInvalido("O arquivo \"" + nome + "\" está compactado, mas danificado ou incompleto");
        }
        return HexFormat.of().formatHex(sha256.digest());
    }

    /** Uma linha gigante caberia no limite do arquivo, mas a análise a guardaria inteira na memória. */
    private void contar(InputStream conteudo, String nome) throws IOException {
        byte[] bloco = new byte[64 * 1024];
        long total = 0;
        long linha = 0;
        int lidos;
        while ((lidos = conteudo.read(bloco)) != -1) {
            total += lidos;
            if (total > limites.descompactado()) {
                throw ErroApi.grandeDemais(
                        "O arquivo \"" + nome + "\" passa de " + mega(limites.descompactado()) + " descompactado");
            }
            for (int i = 0; i < lidos; i++) {
                linha = bloco[i] == '\n' ? 0 : linha + 1;
                if (linha > limites.linha()) {
                    throw ErroApi.pedidoInvalido("O arquivo \"" + nome + "\" tem uma linha com mais de "
                            + mega(limites.linha()) + ". Confira se é um log em texto");
                }
            }
        }
    }

    private static String mega(long bytes) {
        return bytes / MEGA + " MB";
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final class SemFechar extends FilterInputStream {
        SemFechar(InputStream entrada) {
            super(entrada);
        }

        @Override
        public void close() {
            // quem abriu fecha
        }
    }
}
