package logspec.analise;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.GZIPOutputStream;
import logspec.erros.ErroApi;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ArmazemArquivosTest {

    private static final int MIL = 1000;

    @TempDir
    Path raiz;
    private Path pasta;
    private ArmazemArquivos armazem;

    @BeforeEach
    void criar() {
        pasta = raiz.resolve("arquivos");
        armazem = new ArmazemArquivos(pasta, new ArmazemArquivos.Limites(20 * MIL, 200 * MIL, 5 * MIL));
    }

    @Test
    void guardaOConteudoComNomeSorteadoEApaga() throws IOException {
        byte[] log = "Sep  7 10:00:00 h p: a\n".getBytes();

        ArmazemArquivos.Guardado guardado = armazem.guardar(enviado(log), "../../x");

        assertEquals(36, guardado.caminho().length());
        assertEquals(log.length, guardado.tamanho());
        try (Stream<Path> tudo = Files.list(pasta)) {
            assertEquals(List.of(pasta.resolve(guardado.caminho())), tudo.toList());
        }
        try (var entrada = armazem.abrir(guardado.caminho())) {
            assertArrayEquals(log, entrada.readAllBytes());
        }
        armazem.apagar(guardado.caminho());
        assertVazio();
    }

    @Test
    void sha256EhODoArquivoEnviadoMesmoCompactado() throws Exception {
        byte[] gz = gzip(linhas(100 * MIL));

        String esperado = HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(gz));
        assertEquals(esperado, armazem.guardar(enviado(gz), "a.gz").sha256());
    }

    @Test
    void recusaGzQueDescompactaAlemDoLimiteSemGuardarNada() throws IOException {
        byte[] bomba = gzip(linhas(5 * MIL * MIL));
        assertTrue(bomba.length < 20 * MIL, "o teste precisa passar do limite só ao descompactar");
        // Vários blocos de gzip em sequência também contam como um arquivo só.
        byte[] emPartes = Arrays.copyOf(gzip(linhas(150 * MIL)), 2 * gzip(linhas(150 * MIL)).length);
        System.arraycopy(emPartes, 0, emPartes, emPartes.length / 2, emPartes.length / 2);

        assertEquals(413, assertThrows(ErroApi.class, () -> armazem.guardar(enviado(bomba), "b.gz")).situacao());
        assertEquals(413, assertThrows(ErroApi.class, () -> armazem.guardar(enviado(emPartes), "p.gz")).situacao());
        assertVazio();
    }

    @Test
    void recusaArquivoGrandeLinhaGiganteEGzDanificado() throws IOException {
        byte[] gz = gzip(linhas(100 * MIL));

        assertEquals(413, assertThrows(ErroApi.class,
                () -> armazem.guardar(enviado(linhas(21 * MIL)), "a")).situacao());
        assertEquals(400, assertThrows(ErroApi.class,
                () -> armazem.guardar(enviado(gzip(new byte[6 * MIL])), "a")).situacao());
        assertEquals(400, assertThrows(ErroApi.class,
                () -> armazem.guardar(enviado(Arrays.copyOf(gz, gz.length / 2)), "a")).situacao());
        assertVazio();
    }

    @Test
    void soAbreEApagaNomesSorteados() {
        assertThrows(IllegalArgumentException.class, () -> armazem.abrir("../../x"));
        assertThrows(IllegalArgumentException.class, () -> armazem.apagar("/etc/passwd"));
    }

    private void assertVazio() throws IOException {
        if (Files.exists(pasta)) {
            try (Stream<Path> tudo = Files.list(pasta)) {
                assertFalse(tudo.findAny().isPresent());
            }
        }
    }

    private Path enviado(byte[] conteudo) throws IOException {
        return Files.write(Files.createTempFile(raiz, "envio", null), conteudo);
    }

    private static byte[] linhas(int tamanho) {
        byte[] texto = new byte[tamanho];
        for (int i = 0; i < tamanho; i++) {
            texto[i] = (byte) (i % 100 == 99 ? '\n' : 'a');
        }
        return texto;
    }

    private static byte[] gzip(byte[] conteudo) throws IOException {
        ByteArrayOutputStream saida = new ByteArrayOutputStream();
        try (OutputStream gzip = new GZIPOutputStream(saida)) {
            gzip.write(conteudo);
        }
        return saida.toByteArray();
    }
}
