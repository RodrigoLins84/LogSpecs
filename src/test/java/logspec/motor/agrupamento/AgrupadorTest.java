package logspec.motor.agrupamento;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import logspec.motor.ConjuntoRegrasCompilado;
import logspec.motor.leitura.LeitorRegistros;
import logspec.motor.regra.Evento;
import logspec.regras.LeitorRegras;
import org.junit.jupiter.api.Test;

/** Casos pequenos, com as regras de exemplo. */
class AgrupadorTest {

    private static final String JAVA = "standalone.sh[10]: ";
    private static final String ERRO = JAVA + "21:00:00,000 ERROR [a.B] (t1) Falhou: java.lang.IllegalStateException: x";

    private static final String KERNEL = "kernel: [1.5] ";
    private static final String OOPS = KERNEL + "Unable to handle kernel paging request";
    private static final String FIM = KERNEL + "---[ end trace 1 ]---";

    private final List<Evento> eventos = new ArrayList<>();
    /** Quantos eventos já tinham saído depois de cada registro. */
    private final List<Integer> liberados = new ArrayList<>();

    @Test
    void juntaAsContinuacoesMesmoComOutraOrigemNoMeio() throws IOException {
        agrupar(em(0, ERRO), em(0, JAVA + "#011at a.B.c(B.java:1)"), em(0, "CRON[1]: (root) CMD (/a.sh)"),
                em(0, JAVA + "Caused by: java.net.ConnectException: y"));

        assertLinhas(List.of(1L, 2L, 4L), List.of(3L));
        assertEquals("stack_trace_java", eventos.get(0).agrupamento());
        assertEquals("excecao_java", eventos.get(0).regra());
        assertNull(eventos.get(1).agrupamento());
    }

    @Test
    void linhaSozinhaNaoEGrupo() throws IOException {
        agrupar(em(0, ERRO), em(0, JAVA + "21:00:00,000 INFO  [stdout] (t1) Relatorio 15 min"));

        assertLinhas(List.of(1L), List.of(2L));
        assertNull(eventos.get(0).agrupamento());
        assertEquals("NAO_RECONHECIDO", eventos.get(0).categoria());
    }

    @Test
    void linhaComCabecalhoInternoOuForaDosTrechosNaoContinua() throws IOException {
        agrupar(em(0, ERRO), em(0, JAVA + "21:00:00,000 INFO  [a.B] (t1) \tat a.B.c(B.java:1)"),
                em(0, JAVA + "outra coisa"), em(0, JAVA + "#011at a.B.d(B.java:2)"));

        assertLinhas(List.of(1L), List.of(2L), List.of(3L, 4L));
    }

    @Test
    void continuacaoSemEventoAnteriorNaoSePerde() throws IOException {
        agrupar(em(0, JAVA + "#011at a.B.c(B.java:1)"), em(0, JAVA + "#011at a.B.d(B.java:2)"));

        assertLinhas(List.of(1L, 2L));
    }

    @Test
    void stackTracesIntercaladosDePidsDiferentesNaoSeMisturam() throws IOException {
        String outro = "standalone.sh[20]: ";
        agrupar(em(0, ERRO), em(0, outro + "21:00:00,000 ERROR [a.B] (t1) Outra: java.io.IOException"),
                em(0, JAVA + "#011at a.B.c(B.java:1)"), em(0, outro + "#011at x.Y.z(Y.java:1)"),
                em(0, JAVA + "Caused by: java.net.ConnectException"), em(0, outro + "Caused by: java.io.EOFException"));

        assertLinhas(List.of(1L, 3L, 5L), List.of(2L, 4L, 6L));
    }

    @Test
    void linhaSemCabecalhoDoSyslogFicaComORegistroAnteriorESemFormarGrupo() throws IOException {
        agrupar(em(0, ERRO), "\tat solta.A.b(A.java:1)");

        assertLinhas(List.of(1L, 2L));
        assertNull(eventos.get(0).agrupamento());
    }

    @Test
    void entreContinuacoesValeAUltimaEONomeDaRegraVence() throws IOException {
        agrupar(em(0, ERRO), em(0, JAVA + "Caused by: a.Primeira: y"), em(0, JAVA + "org.Outra: na continuação"),
                em(0, JAVA + "Caused by: b.Raiz"), em(0, JAVA + "#011... 3 more"));

        assertEquals(Map.of("mensagem", "Falhou", "excecao", "java.lang.IllegalStateException", "detalhe", "x",
                "causa", "b.Raiz", "omitidas", "3"), eventos.getFirst().campos());
    }

    @Test
    void grupoSemRegraGuardaOsCamposDasContinuacoes() throws IOException {
        agrupar(em(0, JAVA + "sem regra"), em(0, JAVA + "Caused by: a.Causa"));

        assertEquals("NAO_RECONHECIDO", eventos.getFirst().categoria());
        assertEquals(Map.of("causa", "a.Causa"), eventos.getFirst().campos());
    }

    @Test
    void inicioFimRecebeTudoDaOrigemAteOFim() throws IOException {
        agrupar(em(0, OOPS), em(0, KERNEL + "qualquer coisa"), em(0, "CRON[1]: x"), em(0, "kernel: sem cabeçalho interno"),
                em(0, FIM), em(0, KERNEL + "depois"));

        assertLinhas(List.of(1L, 2L, 4L, 5L), List.of(3L), List.of(6L));
        assertEquals("kernel_falha", eventos.get(0).regra());
        assertEquals(Fechamento.FIM, eventos.get(0).fechamento());
        assertNull(eventos.get(1).fechamento());
        assertNull(eventos.get(2).agrupamento());
    }

    @Test
    void grupoDoKernelSemFimFechaComFimDoLog() throws IOException {
        agrupar(em(0, OOPS), em(0, KERNEL + "Call trace:"));

        assertLinhas(List.of(1L, 2L));
        assertEquals(Fechamento.FIM_DO_LOG, eventos.getFirst().fechamento());
    }

    @Test
    void grupoDoKernelComUmaLinhaSoContinuaSendoGrupo() throws IOException {
        agrupar(em(0, OOPS));

        assertEquals("falha_kernel", eventos.getFirst().agrupamento());
        assertEquals("kernel_falha", eventos.getFirst().regra());
    }

    @Test
    void stackTraceNaoTemFechamento() throws IOException {
        agrupar(em(0, ERRO), em(0, JAVA + "#011at a.B.c(B.java:1)"));

        assertNull(eventos.getFirst().fechamento());
    }

    @Test
    void traceMaiorQueOLimiteViraOutroEventoSemPerderLinhas() throws IOException {
        String continua = em(0, JAVA + "#011at a.B.c(B.java:1)");
        agrupar(3, 2, em(0, ERRO), continua, continua, continua, continua, continua, continua);

        assertLinhas(List.of(1L, 2L, 3L), List.of(4L, 5L, 6L), List.of(7L));
        assertEquals("excecao_java", eventos.getFirst().regra());
        assertEquals("NAO_RECONHECIDO", eventos.getLast().categoria());
    }

    @Test
    void excedenteDoKernelViraEventosAvulsos() throws IOException {
        agrupar(3, 2, em(0, OOPS), em(0, KERNEL + "a"), em(0, KERNEL + "b"), em(0, KERNEL + "c"), em(0, KERNEL + "d"));

        assertLinhas(List.of(1L, 2L, 3L), List.of(4L), List.of(5L));
        assertEquals(Fechamento.LIMITE, eventos.get(0).fechamento());
        assertNull(eventos.get(1).agrupamento());
    }

    @Test
    void fimNaUltimaLinhaPermitidaFechaComFim() throws IOException {
        agrupar(2, 2, em(0, OOPS), em(0, FIM));

        assertEquals(Fechamento.FIM, eventos.getFirst().fechamento());
    }

    @Test
    void linhasSemCabecalhoDoSyslogContamNoLimiteESaemInteiras() throws IOException {
        agrupar(3, 2, em(0, OOPS), em(0, KERNEL + "a"), "solta 1", "solta 2", em(0, KERNEL + "b"));

        assertLinhas(List.of(1L, 2L, 3L, 4L), List.of(5L));
        assertEquals(Fechamento.LIMITE, eventos.getFirst().fechamento());
    }

    @Test
    void intervaloContaDesdeAUltimaLinhaDoGrupo() throws IOException {
        String continua = JAVA + "#011at a.B.c(B.java:1)";
        agrupar(em(0, ERRO), em(2, continua), em(4, continua), em(7, continua));

        assertLinhas(List.of(1L, 2L, 3L), List.of(4L));
    }

    @Test
    void grupoDoKernelFechaPeloIntervalo() throws IOException {
        agrupar(em(0, OOPS), em(2, KERNEL + "a"), em(5, KERNEL + "b"));

        assertLinhas(List.of(1L, 2L), List.of(3L));
        assertEquals(Fechamento.INTERVALO, eventos.getFirst().fechamento());
    }

    @Test
    void recuoDoRelogioMaiorQueOIntervaloSepara() throws IOException {
        agrupar(em(60, OOPS), em(58, KERNEL + "a"), em(0, KERNEL + "b"));

        assertLinhas(List.of(1L, 2L), List.of(3L));
        assertEquals(Fechamento.INTERVALO, eventos.getFirst().fechamento());
    }

    @Test
    void eventoSoSaiQuandoNadaMaisPodeEntrarNeleENoAnterior() throws IOException {
        agrupar(em(0, "CRON[1]: a"), em(0, ERRO), em(0, "CRON[1]: b"), em(1, JAVA + "#011at a.B.c(B.java:1)"),
                em(1, OOPS), em(1, JAVA + "21:00:01,000 INFO  [stdout] (t1) Relatorio 15 min"), em(1, FIM));

        assertLinhas(List.of(1L), List.of(2L, 4L), List.of(3L), List.of(5L, 7L), List.of(6L));
        assertEquals(List.of(1, 1, 1, 1, 1, 3, 4), liberados);
    }

    @Test
    void linhaDeOutraOrigemVenceOIntervalo() throws IOException {
        agrupar(em(0, OOPS), em(10, "CRON[1]: a"), em(11, "CRON[1]: b"));

        assertEquals(List.of(0, 2, 3), liberados);
        assertEquals(Fechamento.INTERVALO, eventos.getFirst().fechamento());
    }

    @Test
    void relogiosDiferentesEntreHostsNaoPartemOGrupo() throws IOException {
        agrupar(em(0, ERRO), "Sep  7 21:30:00 outro CRON[1]: a", em(1, JAVA + "#011at a.B.c(B.java:1)"),
                "Sep  7 21:30:01 outro CRON[1]: b", em(2, JAVA + "#011... 3 more"));

        assertLinhas(List.of(1L, 3L, 5L), List.of(2L), List.of(4L));
    }

    @Test
    void outroHostTambemVenceOIntervaloPeloProprioRelogio() throws IOException {
        agrupar(em(0, OOPS), "Sep  7 21:30:00 outro CRON[1]: a", "Sep  7 21:30:03 outro CRON[1]: b");

        assertEquals(List.of(0, 0, 3), liberados);
    }

    /** A linha 3 repete o horário da 1, mas é a primeira do outro host depois que o grupo começou. */
    @Test
    void oRelogioDoOutroHostContaDesdeAPrimeiraLinhaDepoisDoGrupo() throws IOException {
        agrupar("Sep  7 21:30:00 outro CRON[1]: a", em(0, OOPS), "Sep  7 21:30:00 outro CRON[1]: b",
                "Sep  7 21:30:03 outro CRON[1]: c");

        assertEquals(List.of(1, 1, 1, 4), liberados);
    }

    @Test
    void logLongoNaoSeAcumula() throws IOException {
        String[] linhas = new String[3000];
        for (int i = 0; i < linhas.length; i++) {
            linhas[i] = em(i, i % 2 == 0 ? JAVA + "x" : "CRON[1]: x");
        }
        agrupar(linhas);

        for (int i = 0; i < linhas.length; i++) {
            assertTrue(i + 1 - liberados.get(i) <= 3, "acumulou eventos na linha " + (i + 1));
        }
    }

    private void assertLinhas(List<?>... esperadas) {
        assertEquals(List.of(esperadas), eventos.stream().map(Evento::linhas).toList());
    }

    private void agrupar(String... linhas) throws IOException {
        agrupar(500, 2, linhas);
    }

    private void agrupar(int maxLinhas, int intervaloMaxSegundos, String... linhas) throws IOException {
        Agrupador agrupador = new Agrupador(regras(maxLinhas, intervaloMaxSegundos), eventos::add);
        byte[] log = String.join("\n", linhas).getBytes(StandardCharsets.UTF_8);
        LeitorRegistros.ler(List.of(() -> new ByteArrayInputStream(log)), LocalDate.of(2026, 9, 8), registro -> {
            agrupador.receber(registro);
            liberados.add(eventos.size());
        });
        agrupador.concluir();
    }

    /** As regras de exemplo, com os mesmos limites nos dois agrupamentos. */
    private static ConjuntoRegrasCompilado regras(int maxLinhas, int intervaloMaxSegundos) throws IOException {
        ObjectNode json = (ObjectNode) new ObjectMapper().readTree(Path.of("examples/orangepi.regras.json").toFile());
        json.get("agrupamentos").forEach(a -> ((ObjectNode) a)
                .put("maxLinhas", maxLinhas).put("intervaloMaxSegundos", intervaloMaxSegundos));
        return ConjuntoRegrasCompilado.compilar(new LeitorRegras().ler(json.toString()));
    }

    /** Linha do syslog, {@code segundo} segundos depois das 21h. */
    private static String em(int segundo, String resto) {
        return "Sep  7 21:%02d:%02d h %s".formatted(segundo / 60, segundo % 60, resto);
    }
}
