package logspec.motor.heartbeat;

import static logspec.motor.Eventos.em;
import static logspec.motor.Eventos.evento;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import logspec.motor.heartbeat.FalhaHeartbeat.Tipo;
import logspec.motor.modelo.Heartbeat;
import logspec.motor.modelo.Severidade;
import org.junit.jupiter.api.Test;

/** Heartbeat de 10 s com tolerância de 5 s: o limite é 15 s. */
class VigiaHeartbeatsTest {

    private final HorariosDoLog log = new HorariosDoLog();
    private final VigiaHeartbeats vigia = new VigiaHeartbeats(List.of(
            new Heartbeat("hb", "Teste", "batida", List.of("pino"), 10, 5, Severidade.ERRO)));

    @Test
    void semBuracoMaiorQueOLimiteNaoHaFalha() {
        linhas(0);
        batidas(15, 30, 45);
        linhas(60);

        assertEquals(List.of(), vigia.concluir(log));
    }

    @Test
    void interrupcao() {
        batidas(0, 10);
        linhas(30);
        batidas(50, 60);

        assertEquals(List.of(falha(Tipo.INTERRUPCAO, 10, 50, 3, false)), vigia.concluir(log));
    }

    @Test
    void atrasoNoInicio() {
        linhas(0, 5);
        batidas(16);

        assertEquals(List.of(falha(Tipo.ATRASO_NO_INICIO, 0, 16, 1, false)), vigia.concluir(log));
    }

    @Test
    void naoVoltou() {
        batidas(0, 10);
        linhas(20, 71);

        assertEquals(List.of(falha(Tipo.NAO_VOLTOU, 10, 71, 5, false)), vigia.concluir(log));
    }

    @Test
    void nuncaOcorreuEUmaFalhaSoSemChave() {
        linhas(0, 50, 100);

        assertEquals(List.of(new FalhaHeartbeat("hb", Tipo.NUNCA_OCORREU, Map.of(), em(0), em(100), 100, 9, false)),
                vigia.concluir(log));
    }

    @Test
    void nuncaOcorreuExigeUmLogMaisLongoQueOLimite() {
        linhas(0, 15);

        assertEquals(List.of(), vigia.concluir(log));
    }

    @Test
    void logVazioNaoTemFalha() {
        assertEquals(List.of(), vigia.concluir(log));
    }

    @Test
    void logParadoNaoSeConfundeComTarefaParada() {
        linhas(0);
        batidas(0);
        linhas(0);
        batidas(100);
        linhas(100);

        assertEquals(List.of(falha(Tipo.INTERRUPCAO, 0, 100, 9, true)), vigia.concluir(log));
    }

    @Test
    void linhaForaDeOrdemDentroDoBuracoConta() {
        batidas(0, 100);
        linhas(50, 101);

        assertEquals(List.of(falha(Tipo.INTERRUPCAO, 0, 100, 9, false)), vigia.concluir(log));
    }

    @Test
    void relogioQueVoltaNaoGeraFalha() {
        batidas(1000, 1010, 1000 - 60, 950, 960);

        assertEquals(List.of(), vigia.concluir(log));
    }

    @Test
    void depoisQueORelogioVoltaAsDistanciasSaoMedidasDoNovoHorario() {
        batidas(100, 110, 80, 120);

        // As batidas de 100 e 110 também são linhas do log, então o período não ficou vazio.
        assertEquals(List.of(falha(Tipo.INTERRUPCAO, 80, 120, 3, false)), vigia.concluir(log));
    }

    @Test
    void cadaHostECadaChaveTemASuaSerie() {
        for (int s = 0; s <= 40; s += 10) {
            batida(s, "a", "1");
            if (s != 10 && s != 20) {
                batida(s, "a", "2");
                batida(s, "b", "1");
            }
        }

        assertEquals(List.of(Map.of("host", "a", "pino", "2"), Map.of("host", "b", "pino", "1")),
                vigia.concluir(log).stream().map(FalhaHeartbeat::chave).toList());
    }

    @Test
    void campoChamadoHostNaoEscondeOHostDoLog() {
        VigiaHeartbeats comHost = new VigiaHeartbeats(List.of(
                new Heartbeat("hb", "Teste", "batida", List.of("host"), 10, 5, Severidade.ERRO)));
        log.receber(em(0));
        log.receber(em(100));
        comHost.receber(evento(0, "a", "batida", Severidade.INFO, Map.of("host", "x")));

        assertEquals(Map.of("host", "a", "campo.host", "x"), comHost.concluir(log).getFirst().chave());
    }

    private void linhas(long... segundos) {
        for (long s : segundos) {
            log.receber(em(s));
        }
    }

    private void batidas(long... segundos) {
        for (long s : segundos) {
            batida(s, "h", "13");
        }
    }

    private void batida(long segundo, String host, String pino) {
        log.receber(em(segundo));
        vigia.receber(evento(segundo, host, "batida", Severidade.INFO, Map.of("pino", pino)));
    }

    private static FalhaHeartbeat falha(Tipo tipo, long de, long ate, long perdidas, boolean logSemLinhas) {
        return new FalhaHeartbeat("hb", tipo, Map.of("host", "h", "pino", "13"), em(de), em(ate), ate - de, perdidas,
                logSemLinhas);
    }
}
