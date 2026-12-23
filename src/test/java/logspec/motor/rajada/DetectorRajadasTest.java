package logspec.motor.rajada;

import static logspec.motor.Eventos.em;
import static logspec.motor.Eventos.evento;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import logspec.motor.modelo.Rajada;
import logspec.motor.modelo.Severidade;
import org.junit.jupiter.api.Test;

/** Pelo menos 3 erros em 5 s. */
class DetectorRajadasTest {

    private static final Map<String, String> ETH0 = Map.of("interface", "eth0");

    private final DetectorRajadas detector = new DetectorRajadas(
            List.of(new Rajada("r", Severidade.ERRO, 5, 3)));

    @Test
    void contaTodasAsOcorrenciasDaJanelaInclusiveNoLimite() {
        erros(0, 1, 2, 5);

        assertEquals(List.of(rajada(4, 0, 5)), detector.concluir());
    }

    @Test
    void menosQueOMinimoNaoERajada() {
        erros(0, 1, 6);

        assertEquals(List.of(), detector.concluir());
    }

    @Test
    void aJanelaAndaAteAcharUmaRajada() {
        erros(0, 4, 6, 8);

        assertEquals(List.of(rajada(3, 4, 8)), detector.concluir());
    }

    @Test
    void depoisDeUmaRajadaABuscaSegueDaOcorrenciaSeguinte() {
        erros(0, 1, 2, 6, 7, 8, 20);

        assertEquals(List.of(rajada(3, 0, 2), rajada(3, 6, 8)), detector.concluir());
    }

    @Test
    void relogioQueVoltaSeparaAsJanelas() {
        erros(100, 101, 50, 51);

        assertEquals(List.of(), detector.concluir());
    }

    @Test
    void hostRegraECamposDiferentesNaoSeSomam() {
        detector.receber(evento(0, "h", "link", Severidade.ERRO, ETH0));
        detector.receber(evento(0, "x", "link", Severidade.ERRO, ETH0));
        detector.receber(evento(0, "h", "outra", Severidade.ERRO, ETH0));
        detector.receber(evento(0, "h", "link", Severidade.ERRO, Map.of("interface", "eth1")));

        assertEquals(List.of(), detector.concluir());
    }

    @Test
    void severidadeMenorENaoReconhecidosFicamDeFora() {
        for (int i = 0; i < 3; i++) {
            detector.receber(evento(i, "h", "link", Severidade.AVISO, ETH0));
            detector.receber(evento(i, "h", null, Severidade.CRITICO, Map.of()));
        }

        assertEquals(List.of(), detector.concluir());
    }

    @Test
    void severidadeMaiorConta() {
        for (int i = 0; i < 3; i++) {
            detector.receber(evento(i, "h", "link", Severidade.CRITICO, ETH0));
        }

        assertEquals(List.of(rajada(3, 0, 2)), detector.concluir());
    }

    @Test
    void oDescarteDasJanelasVencidasNaoPerdeRajadas() {
        erros(0, 1, 2);
        for (int i = 0; i < 25_000; i++) {
            detector.receber(evento(10 + i, "h", "link", Severidade.ERRO, Map.of("n", "" + i)));
        }
        erros(30_000, 30_001, 30_002);

        assertEquals(List.of(rajada(3, 0, 2), rajada(3, 30_000, 30_002)), detector.concluir());
    }

    private void erros(long... segundos) {
        for (long s : segundos) {
            detector.receber(evento(s, "h", "link", Severidade.ERRO, ETH0));
        }
    }

    private static RajadaEncontrada rajada(long quantidade, long de, long ate) {
        return new RajadaEncontrada("r", "h", "link", ETH0, quantidade, em(de), em(ate));
    }
}
