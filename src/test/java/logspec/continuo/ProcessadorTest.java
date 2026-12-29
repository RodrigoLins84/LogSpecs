package logspec.continuo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import logspec.BancoDeTeste;
import logspec.regras.RegrasRecusadasException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** O segundo plano fica desligado: cada teste decide quando processar. */
@QuarkusTest
@WithTestResource(BancoDeTeste.class)
class ProcessadorTest {

    static final Path EXEMPLO = Path.of("examples/syslog-orangepi.log");
    private static final String JAVA = "standalone.sh[10]: ";
    private static final String ERRO = JAVA + "21:00:00,000 ERROR [a.B] (t1) Falhou: java.lang.IllegalStateException: x";
    private static final String QUADRO = JAVA + "#011at a.B.c(B.java:1)";
    private static final String OOPS = "kernel: [1.5] Unable to handle kernel paging request";

    @Inject
    DataSource banco;

    @Inject
    Processador processador;

    @ParameterizedTest
    @ValueSource(ints = {1, 7, 100, 1000})
    void qualquerTamanhoDePaginaDaOResultadoDoArquivoInteiro(int tamanho) throws IOException {
        List<String> linhas = Files.readAllLines(EXEMPLO);
        LogDeTeste log = new LogDeTeste(banco);
        for (int i = 0; i < linhas.size(); i += tamanho) {
            log.enviar(linhas.subList(i, Math.min(i + tamanho, linhas.size())));
            processar(log);
        }
        fechar(log);

        log.conferir(linhas);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5, 6, 7, 8})
    void cortesSorteadosComProcessamentoEntreAsPaginas(int semente) throws IOException {
        Random sorte = new Random(semente);
        List<String> linhas = Files.readAllLines(EXEMPLO);
        LogDeTeste log = new LogDeTeste(banco);
        for (int i = 0; i < linhas.size();) {
            int fim = Math.min(linhas.size(), i + 1 + sorte.nextInt(30));
            log.enviar(linhas.subList(i, fim));
            if (sorte.nextInt(3) > 0) {
                processar(log);
            }
            i = fim;
        }
        fechar(log);

        log.conferir(linhas);
    }

    /** Mais linhas do que cabem em um lote. */
    @Test
    void variosLotesSeguidos() throws IOException {
        List<String> exemplo = Files.readAllLines(EXEMPLO);
        List<String> linhas = new ArrayList<>();
        LogDeTeste log = new LogDeTeste(banco);
        for (int i = 0; i < 50; i++) {
            log.enviar(exemplo);
            linhas.addAll(exemplo);
        }
        assertTrue(processador.processarLote(log.id, () -> false), "deveria sobrar para outro lote");
        fechar(log);

        log.conferir(linhas);
    }

    @Test
    void stackTraceDivididoEntreDuasPaginasViraUmEvento() {
        LogDeTeste log = new LogDeTeste(banco);
        log.enviar(em(0, ERRO), em(0, QUADRO));
        processar(log);
        assertEquals(List.of("NAO_PROCESSADA", "NAO_PROCESSADA"), log.situacoes());

        log.enviar(em(1, QUADRO), em(9, "CRON[1]: a"));
        fechar(log);

        assertEquals(List.of("1,2,3", "4"), log.linhasDosEventos());
        assertEquals(List.of("PROCESSADA", "PROCESSADA", "PROCESSADA", "SEM_REGRA"), log.situacoes());
        assertEquals(List.of("stack_trace_java|excecao_java", "null|null"), log.consultar(
                "select agrupamento, regra from evento_continuo where log_id = ? order by id"));
    }

    @Test
    void grupoAbertoSoFechaDepoisDeDezMinutosSemPaginas() {
        LogDeTeste log = new LogDeTeste(banco);
        log.enviar(em(0, OOPS), em(0, "kernel: [1.6] Call trace:"));
        log.ultimoRecebimentoHa(590);
        processar(log);
        assertEquals(List.of("NAO_PROCESSADA", "NAO_PROCESSADA"), log.situacoes());
        assertTrue(processador.comPendentes().contains(log.id));

        log.ultimoRecebimentoHa(601);
        processar(log);
        assertEquals(List.of("1,2"), log.linhasDosEventos());
        assertEquals(List.of("falha_kernel"), log.consultar("select agrupamento from evento_continuo where log_id = ?"));
        assertFalse(processador.comPendentes().contains(log.id));
    }

    @Test
    void linhasSemCabecalhoOuEmBrancoFicamComOEventoAnterior() {
        LogDeTeste log = new LogDeTeste(banco);
        log.enviar("", "solta");
        processar(log);
        // No começo do log não há evento anterior.
        assertEquals(List.of("SEM_REGRA", "SEM_REGRA"), log.situacoes());
        assertEquals(List.of(), log.linhasDosEventos());

        log.enviar(em(0, OOPS), "", em(1, "kernel: [1.6] Call trace:"));
        fechar(log);
        log.enviar("continua", " ", em(60, "CRON[1]: a"), "");
        fechar(log);

        assertEquals(List.of("3,4,5,6,7", "8,9"), log.linhasDosEventos());
        assertEquals("SEM_REGRA,SEM_REGRA,PROCESSADA,PROCESSADA,PROCESSADA,PROCESSADA,PROCESSADA,SEM_REGRA,SEM_REGRA",
                String.join(",", log.situacoes()));
    }

    /** Interrompe em cada ponto do primeiro lote, como se o aplicativo parasse ali. */
    @Test
    void interrompidoNoMeioCompletaSemRepetir() throws IOException {
        List<String> linhas = Files.readAllLines(EXEMPLO);
        LogDeTeste log = new LogDeTeste(banco);
        log.enviar(linhas.subList(0, 150));
        processar(log);
        List<String> antes = log.situacoes();
        assertTrue(antes.contains("PROCESSADA") && antes.contains("NAO_PROCESSADA"));
        log.enviar(linhas.subList(150, linhas.size()));
        for (int parada : List.of(1, 50, 120)) {
            AtomicInteger lidas = new AtomicInteger();
            assertThrows(Processador.AplicativoParando.class,
                    () -> processador.processarLote(log.id, () -> lidas.incrementAndGet() > parada));
        }
        assertEquals(antes, log.situacoes().subList(0, 150));
        assertEquals(Collections.nCopies(linhas.size() - 150, "NAO_PROCESSADA"),
                log.situacoes().subList(150, linhas.size()));
        fechar(log);

        log.conferir(linhas);
    }

    @Test
    void falhaAoGravarDesfazOLoteInteiro() throws IOException {
        List<String> linhas = Files.readAllLines(EXEMPLO);
        LogDeTeste log = new LogDeTeste(banco);
        log.enviar(linhas);
        String nome = "recusa_" + log.id.toString().replace('-', '_');
        // O gatilho deixa gravar os eventos e recusa a mudança das linhas, que vem depois.
        executar("create function " + nome + "() returns trigger language plpgsql as "
                + "$$ begin raise exception 'recusada'; end $$");
        executar("create trigger " + nome + " before update on linha_log for each row when (old.log_id = '" + log.id
                + "' and old.numero = 200) execute function " + nome + "()");
        try {
            assertThrows(RuntimeException.class, () -> processador.processarLote(log.id, () -> false));
            assertEquals(List.of("0"), log.consultar("select count(*) from evento_continuo where log_id = ?"));
        } finally {
            executar("drop function " + nome + " cascade");
        }
        fechar(log);
        log.conferir(linhas);
    }

    @Test
    void regrasRecusadasDeixamAsLinhasPendentes() {
        LogDeTeste log = new LogDeTeste(banco);
        log.enviar(em(0, OOPS), em(60, "CRON[1]: a"), em(61, "CRON[1]: b"));
        String versao = "from log_maquina l join tipo_log t on t.id = l.tipo_id where v.conjunto_id = t.conjunto_id "
                + "and l.id = ?";
        String boas = log.regras.toString();
        log.executar("update versao_regras v set regras = '{}' " + versao);
        assertThrows(RegrasRecusadasException.class, () -> processar(log));
        assertEquals(Collections.nCopies(3, "NAO_PROCESSADA"), log.situacoes());

        log.executar("update versao_regras v set regras = '" + boas.replace("'", "''").replace("?", "??")
                + "'::jsonb " + versao);
        processar(log);
        assertEquals(List.of("PROCESSADA", "SEM_REGRA", "NAO_PROCESSADA"), log.situacoes());
    }

    @Test
    void logQueNaoExisteMaisNaoFazNada() {
        assertFalse(processador.processarLote(UUID.randomUUID(), () -> false));
    }

    private void processar(LogDeTeste log) {
        while (processador.processarLote(log.id, () -> false)) {
            // segue até o fim
        }
    }

    private void fechar(LogDeTeste log) {
        log.ultimoRecebimentoHa(3600);
        processar(log);
    }

    private void executar(String sql) {
        try (var conexao = banco.getConnection(); var comando = conexao.createStatement()) {
            comando.execute(sql);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Linha do syslog, {@code segundo} segundos depois das 21h. */
    static String em(int segundo, String resto) {
        return "Sep  7 21:%02d:%02d h %s".formatted(segundo / 60, segundo % 60, resto);
    }
}
