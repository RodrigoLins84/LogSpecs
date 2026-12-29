package logspec.enviador;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Random;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class LeituraTest {

    private static final int MEGA = 1024 * 1024;

    @TempDir
    Path pasta;

    @ParameterizedTest
    @ValueSource(strings = {"syslog", "syslog.1.gz"})
    void recomecaDeQualquerLinha(String nome) throws IOException {
        Path arquivo = pasta.resolve(nome);
        List<String> linhas = IntStream.range(0, 3000).mapToObj(i -> i % 7 == 0 ? "" : "linha é nº " + i).toList();
        Arquivos.gravar(arquivo, String.join("\n", linhas) + "\n");

        List<Linha> todas = ler(arquivo, 0, false);
        assertEquals(linhas, textos(todas));
        for (int i : new int[] {0, 1, 6, 7, 1500, 2998}) {
            assertEquals(linhas.subList(i + 1, 3000), textos(ler(arquivo, todas.get(i).fim(), false)));
        }
        assertEquals(List.of(), ler(arquivo, todas.getLast().fim(), false));
    }

    @Test
    void linhaPelaMetadeSoVaiSeOArquivoEstiverEncerrado() throws IOException {
        Path arquivo = pasta.resolve("syslog");
        Arquivos.gravar(arquivo, "a\nmeta");
        assertEquals(List.of("a"), textos(ler(arquivo, 0, false)));
        assertEquals(List.of("a", "meta"), textos(ler(arquivo, 0, true)));
        assertEquals(6, ler(arquivo, 0, true).getLast().fim());
    }

    @Test
    void identidadeEhOSha256DaPrimeiraLinha() throws Exception {
        String esperada = HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest("primeira é".getBytes(StandardCharsets.UTF_8)));
        Path arquivo = pasta.resolve("syslog");
        Arquivos.gravar(arquivo, "primeira é");
        assertNull(identidade(arquivo, false));
        assertEquals(esperada, identidade(arquivo, true));
        Arquivos.gravar(arquivo, "primeira é\nsegunda\n");
        assertEquals(esperada, identidade(arquivo, false));
        Path compactado = pasta.resolve("syslog.2.gz");
        Arquivos.gravar(compactado, "primeira é\nsegunda\n");
        assertEquals(esperada, identidade(compactado, true));
        Arquivos.gravar(arquivo, "");
        assertNull(identidade(arquivo, true));
    }

    @Test
    void paginaFechaEmMilLinhasOuEmQuatroMegasDeJson() throws IOException {
        Path arquivo = pasta.resolve("syslog");
        Arquivos.gravar(arquivo, "x\n".repeat(2500));
        assertEquals(List.of(1000, 1000, 500), paginas(arquivo).stream().map(p -> p.linhas().size()).toList());

        // 100 KB zerados ocupam 600 KB no JSON.
        Arquivos.gravar(arquivo, ("\0".repeat(100 * 1024) + "\n").repeat(20));
        List<Pagina> paginas = paginas(arquivo);
        assertEquals(List.of(6, 6, 6, 2), paginas.stream().map(p -> p.linhas().size()).toList());
        assertEquals(Files.size(arquivo), paginas.getLast().posicao());

        // Uma linha de 1 MB zerada passa dos 4 MB, mas cabe nos 8 do servidor.
        Arquivos.gravar(arquivo, "a\n" + "\0".repeat(MEGA) + "\nb\n");
        assertEquals(List.of(1, 1, 1), paginas(arquivo).stream().map(p -> p.linhas().size()).toList());
    }

    @Test
    void linhaDeUmMegaVaiInteiraEUmaMaiorEhDividida() throws IOException {
        Path arquivo = pasta.resolve("syslog");
        Arquivos.gravar(arquivo, "x".repeat(MEGA) + "\nfim\n");
        assertEquals(List.of(MEGA, 3), ler(arquivo, 0, false).stream().map(l -> l.texto().length()).toList());

        // O corte cairia no meio de um "é".
        String grande = "a" + "é".repeat(MEGA + 10);
        Arquivos.gravar(arquivo, grande + "\nfim\n");
        List<Linha> linhas = ler(arquivo, 0, false);
        assertEquals(List.of(true, true, false, false), linhas.stream().map(Linha::cortada).toList());
        assertEquals(grande, linhas.stream().limit(3).map(Linha::texto).collect(Collectors.joining()));
        assertTrue(linhas.stream().allMatch(l -> l.texto().getBytes(StandardCharsets.UTF_8).length <= MEGA));
        // Recomeça do meio da linha.
        assertEquals(textos(linhas).subList(1, 4), textos(ler(arquivo, linhas.get(0).fim(), false)));
    }

    @Test
    void bytesQueNaoSaoUtf8CabemNoLimiteDepoisDeTrocados() throws IOException {
        Path arquivo = pasta.resolve("syslog");
        byte[] bytes = new byte[MEGA];
        Arrays.fill(bytes, (byte) 0xFF);
        bytes[MEGA - 1] = '\n';
        Files.write(arquivo, bytes);
        List<Linha> linhas = ler(arquivo, 0, false);
        assertEquals(MEGA - 1, linhas.stream().mapToInt(l -> l.texto().length()).sum());
        assertTrue(linhas.stream().allMatch(l -> l.texto().getBytes(StandardCharsets.UTF_8).length <= MEGA));
    }

    @Test
    void gzEstragadoEhLidoAteOndeDer() throws IOException {
        Path arquivo = pasta.resolve("syslog.2.gz");
        var acaso = new Random(1);
        List<String> linhas = IntStream.range(0, 5000).mapToObj(i -> i + " " + acaso.nextLong()).toList();
        Arquivos.gravar(arquivo, String.join("\n", linhas) + "\n");
        Arquivos.cortar(arquivo, 0.5);
        try (ArquivoAberto aberto = ArquivoAberto.abrir(arquivo); LeitorDeLinhas leitor = aberto.ler(0, true)) {
            List<String> lidas = new ArrayList<>();
            for (Linha linha = leitor.proxima(); linha != null; linha = leitor.proxima()) {
                lidas.add(linha.texto());
            }
            assertNotNull(leitor.estrago());
            assertTrue(lidas.size() > 2000, "só " + lidas.size());
            assertEquals(linhas.subList(0, lidas.size() - 1), lidas.subList(0, lidas.size() - 1));
        }
        // Nem o cabeçalho do gzip está inteiro.
        Files.write(arquivo, new byte[] {0x1F, (byte) 0x8B, 8});
        assertNull(identidade(arquivo, true));
    }

    @Test
    void arquivoMenorQueAPosicao() throws IOException {
        for (String nome : List.of("syslog", "syslog.1.gz")) {
            Path arquivo = pasta.resolve(nome);
            Arquivos.gravar(arquivo, "abc\n");
            try (ArquivoAberto aberto = ArquivoAberto.abrir(arquivo)) {
                assertNull(aberto.ler(5, true));
                assertNotNull(aberto.ler(4, true));
            }
        }
    }

    private static String identidade(Path arquivo, boolean encerrado) throws IOException {
        try (ArquivoAberto aberto = ArquivoAberto.abrir(arquivo)) {
            return aberto.identidade(encerrado);
        }
    }

    private static List<Linha> ler(Path arquivo, long posicao, boolean encerrado) throws IOException {
        List<Linha> linhas = new ArrayList<>();
        try (ArquivoAberto aberto = ArquivoAberto.abrir(arquivo); LeitorDeLinhas leitor = aberto.ler(posicao, encerrado)) {
            for (Linha linha = leitor.proxima(); linha != null; linha = leitor.proxima()) {
                linhas.add(linha);
            }
        }
        return linhas;
    }

    private static List<Pagina> paginas(Path arquivo) throws IOException {
        List<Pagina> paginas = new ArrayList<>();
        try (ArquivoAberto aberto = ArquivoAberto.abrir(arquivo); LeitorDeLinhas leitor = aberto.ler(0, false)) {
            Paginador paginador = new Paginador(leitor);
            for (Pagina pagina = paginador.proxima(); pagina != null; pagina = paginador.proxima()) {
                paginas.add(pagina);
            }
        }
        return paginas;
    }

    private static List<String> textos(List<Linha> linhas) {
        return linhas.stream().map(Linha::texto).toList();
    }
}
