package logspec.motor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.LongStream;
import logspec.motor.LogEmPaginas.Fechado;
import logspec.motor.leitura.Fontes;
import logspec.motor.regra.Evento;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** O resultado não pode depender de como o log foi dividido em páginas. */
class AnalisadorContinuoTest {

    private static final Path LOG = Path.of("examples/syslog-orangepi.log");
    private static final LocalDateTime INICIO = LocalDateTime.parse("2026-09-07T21:00:00");
    private static final String JAVA = "standalone.sh[10]: ";
    private static final String ERRO = JAVA + "21:00:00,000 ERROR [a.B] (t1) Falhou: java.lang.IllegalStateException: x";
    private static final String QUADRO = JAVA + "#011at a.B.c(B.java:1)";
    private static final String OOPS = "kernel: [1.5] Unable to handle kernel paging request";

    private final ConjuntoRegrasCompilado regras = RegrasDeExemplo.compilar();

    @ParameterizedTest
    @ValueSource(ints = {1, 7, 100, 1000})
    void oExemploDaOMesmoResultadoEmQualquerPagina(int tamanho) throws IOException {
        List<String> linhas = Files.readAllLines(LOG);
        LogEmPaginas log = new LogEmPaginas(regras, INICIO);
        for (int i = 0; i < linhas.size(); i += tamanho) {
            log.receber(linhas.subList(i, Math.min(i + tamanho, linhas.size())));
            log.processar(false);
        }
        log.processar(true);

        conferir(linhas, log);
    }

    @Test
    void oExemploComCortesSorteados() throws IOException {
        List<String> linhas = Files.readAllLines(LOG);
        for (int semente = 0; semente < 50; semente++) {
            conferir(linhas, emPaginasSorteadas(linhas, new Random(semente)));
        }
    }

    /** Vários hosts, grupos intercalados, relógio que anda para trás e linhas soltas. */
    @Test
    void logsSorteadosComCortesSorteados() throws IOException {
        int grupos = 0;
        for (int semente = 0; semente < 3000; semente++) {
            Random sorte = new Random(semente);
            List<String> linhas = sortearLog(sorte);
            LogEmPaginas log = emPaginasSorteadas(linhas, sorte);
            conferir(linhas, log);
            grupos += (int) log.fechados.stream().filter(f -> f.evento().agrupamento() != null).count();
        }
        assertTrue(grupos > 3000, "poucos grupos sorteados: " + grupos);
    }

    @Test
    void stackTraceDivididoEntreDuasPaginasViraUmEvento() {
        LogEmPaginas log = new LogEmPaginas(regras, INICIO);
        log.receber(List.of(em(0, ERRO), em(0, QUADRO)));
        log.processar(false);
        assertEquals(List.of(), log.fechados);

        log.receber(List.of(em(1, QUADRO), em(9, "CRON[1]: a"), em(9, "CRON[1]: b")));
        log.processar(false);

        // A linha 5 é a última: ainda pode ganhar uma continuação sem cabeçalho.
        assertEquals(List.of(List.of(1L, 2L, 3L), List.of(4L)), log.fechados.stream().map(Fechado::linhas).toList());
        assertEquals("stack_trace_java", log.fechados.getFirst().evento().agrupamento());
    }

    /**
     * A linha 4 sai com o evento da 1. O grupo da 2 segura os seguintes, e é só a linha 4 que mostra, na releitura, que
     * o da 3 venceu antes de o relógio voltar.
     */
    @Test
    void linhaJaProcessadaContinuaMarcandoOTempo() {
        String fim = ": [1.6] ---[ end trace 1 ]---";
        List<String> linhas = List.of(em(0, OOPS), em(0, OOPS.replace("kernel:", "kernel[7]:")), em(5, ERRO),
                em(8, "kernel" + fim), em(6, QUADRO), em(8, "kernel[7]" + fim), em(30, "CRON[1]: a"));
        for (int corte = 1; corte < linhas.size(); corte++) {
            LogEmPaginas log = new LogEmPaginas(regras, INICIO);
            log.receber(linhas.subList(0, corte));
            log.processar(false);
            log.receber(linhas.subList(corte, linhas.size()));
            log.processar(true);
            assertEquals(List.of(List.of(1L, 4L), List.of(2L, 6L), List.of(3L), List.of(5L), List.of(7L)),
                    log.fechados.stream().map(Fechado::linhas).toList(), "corte em " + corte);
        }
    }

    @Test
    void linhasEmBrancoAcompanhamOEventoDaAnterior() {
        LogEmPaginas log = new LogEmPaginas(regras, INICIO);
        log.receber(List.of("", "solta", em(0, ERRO), "", em(0, QUADRO), "\tat solta.A.b(A.java:1)", " ", em(9, "CRON[1]: a")));
        log.processar(true);

        assertEquals(List.of(1L, 2L), log.semRegistro);
        assertEquals(List.of(3L, 4L, 5L, 6L, 7L), log.fechados.getFirst().linhas());
        assertEquals(List.of(3L, 5L, 6L), log.fechados.getFirst().evento().linhas());
    }

    @Test
    void dataQueNaoExisteNoAnoContaComoLinhaSemCabecalho() {
        LogEmPaginas log = new LogEmPaginas(regras, INICIO);
        log.receber(List.of("Feb 28 10:00:00 h app: a", "Feb 29 10:00:00 h app: b", "2026-03-01T10:00:00.5-03:00 h app: c"));
        log.processar(true);

        assertEquals(List.of(List.of(1L, 2L), List.of(3L)), log.fechados.stream().map(Fechado::linhas).toList());
        assertEquals(LocalDateTime.parse("2026-03-01T10:00:00.5"),
                log.fechados.getLast().evento().registro().horario());
    }

    private static LogEmPaginas emPaginasSorteadas(List<String> linhas, Random sorte) {
        LogEmPaginas log = new LogEmPaginas(RegrasDeExemplo.compilar(), INICIO);
        int maior = 1 + sorte.nextInt(20);
        for (int i = 0; i < linhas.size();) {
            int fim = Math.min(linhas.size(), i + 1 + sorte.nextInt(maior));
            log.receber(linhas.subList(i, fim));
            if (sorte.nextInt(3) > 0) {
                log.processar(false);
            }
            i = fim;
        }
        log.processar(true);
        return log;
    }

    private static List<String> sortearLog(Random sorte) {
        List<String> tipos = List.of(ERRO, ERRO, QUADRO, QUADRO, QUADRO, JAVA + "Caused by: java.io.EOFException",
                ERRO.replace("[10]", "[20]"), QUADRO.replace("[10]", "[20]"),
                JAVA + "21:00:00,000 INFO  [stdout] (t1) lendo 48 para  pino 13", OOPS,
                OOPS.replace("kernel:", "kernel[7]:"), "kernel[7]: [1.7] ---[ end trace 1 ]---", "kernel: [1.6] Call trace:",
                "kernel: [1.7] ---[ end trace 1 ]---", "CRON[1]: (root) CMD (/a.sh)",
                "app: message repeated 3 times: [ caiu]");
        List<String> hosts = sorte.nextBoolean() ? List.of("h") : List.of("h", "h", "outro", "mais");
        List<String> linhas = new ArrayList<>();
        int segundo = 100;
        int total = 5 + sorte.nextInt(60);
        for (int i = 0; i < total; i++) {
            segundo += switch (sorte.nextInt(12)) {
                case 0 -> -3;
                case 1 -> 11;
                case 2 -> 2;
                case 3 -> 3;
                case 4, 5 -> 1;
                default -> 0;
            };
            String host = hosts.get(sorte.nextInt(hosts.size()));
            // Os relógios dos hosts não batem.
            int doHost = segundo + 40 * hosts.indexOf(host);
            linhas.add(sorte.nextInt(15) == 0
                    ? "\tat solta.A.b(A.java:1)"
                    : em(doHost, tipos.get(sorte.nextInt(tipos.size()))).replace(" h ", " " + host + " "));
        }
        return linhas;
    }

    private static void conferir(List<String> linhas, LogEmPaginas log) throws IOException {
        List<Evento> inteiro = new ArrayList<>();
        var resultado = Analisador.analisar(RegrasDeExemplo.compilar(),
                List.of(Fontes.texto(linhas.toArray(String[]::new))), LocalDate.parse("2026-09-08"), inteiro::add);

        assertEquals(inteiro, log.fechados.stream().map(Fechado::evento).toList());
        assertEquals(inteiro.stream().map(Evento::linhas).toList(), log.fechados.stream().map(Fechado::linhas).toList());
        assertEquals(LongStream.rangeClosed(1, linhas.size()).boxed().toList(), List.copyOf(log.saidas.keySet()));
        assertTrue(log.saidas.values().stream().allMatch(vezes -> vezes == 1), "linha entregue mais de uma vez");
        assertEquals(LongStream.rangeClosed(1, resultado.totais().linhasSemCabecalho()).boxed().toList(), log.semRegistro);
    }

    /** Linha do syslog, {@code segundo} segundos depois das 21h. */
    private static String em(int segundo, String resto) {
        return "Sep  7 21:%02d:%02d h %s".formatted(segundo / 60, segundo % 60, resto);
    }
}
