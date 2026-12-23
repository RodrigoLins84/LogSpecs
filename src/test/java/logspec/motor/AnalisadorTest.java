package logspec.motor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import logspec.motor.leitura.FonteLinhas;
import logspec.motor.leitura.Fontes;
import logspec.motor.modelo.Severidade;
import logspec.motor.regra.Evento;
import logspec.motor.resultado.ResultadoAnalise;
import logspec.motor.resultado.ResultadoAnalise.Listado;
import logspec.motor.resultado.ResultadoAnalise.NaoReconhecido;
import org.junit.jupiter.api.Test;

class AnalisadorTest {

    private static final String GPIO = " h standalone.sh[1]: 10:00:00,000 INFO  [a] (t) lendo %d para pino 13";

    private final List<Evento> eventos = new ArrayList<>();

    @Test
    void logVazioNaoTemPeriodo() throws IOException {
        ResultadoAnalise resultado = analisar(Fontes.texto("", "linha solta"));

        assertEquals(new ResultadoAnalise.Totais(1, 0, 0, 0, 1), resultado.totais());
        assertNull(resultado.periodo());
        assertEquals(List.of(), resultado.falhasHeartbeat());
        assertEquals(Map.of(Severidade.CRITICO, 0L, Severidade.ERRO, 0L, Severidade.AVISO, 0L, Severidade.INFO, 0L),
                resultado.porSeveridade());
    }

    @Test
    void listasTemLimiteMasOsTotaisEOsEventosNao() throws IOException {
        StringBuilder log = new StringBuilder();
        for (int i = 0; i < 1005; i++) {
            log.append("Sep  7 10:00:00 h outro: mensagem ").append(i).append('\n');
            log.append("Sep  7 10:00:00").append(GPIO.formatted(i)).append('\n');
        }

        ResultadoAnalise resultado = analisar(Fontes.texto(log.toString()));

        assertEquals(1005, resultado.totais().naoReconhecidos());
        assertEquals(2010, eventos.size());
        assertEquals(1000, resultado.naoReconhecidos().size());
        assertEquals(1000, resultado.distribuicoes().get("gpio_leitura").get("valor").size());
        assertEquals(Map.of("naoReconhecidos", 5L, "distribuicoes.gpio_leitura", 5L), resultado.cortados());
    }

    @Test
    void comVariosArquivosOsItensDizemDeQualVieram() throws IOException {
        ResultadoAnalise resultado = analisar(
                Fontes.texto("Sep  7 10:00:00 h outro: a"), Fontes.texto("Sep  7 10:00:01 h outro: b"));

        assertEquals(List.of(new NaoReconhecido(0, 1, "outro", Severidade.INFO, 1, "a"),
                new NaoReconhecido(1, 1, "outro", Severidade.INFO, 1, "b")), resultado.naoReconhecidos());
    }

    @Test
    void frasesIguaisSaoContadasJuntasEChavesDoLogNaoSaoTrocadas() throws IOException {
        String link = "Sep  7 10:00:0%d h kernel: {tentativas}: link down, transmission failed after 3 retries";

        ResultadoAnalise resultado = analisar(Fontes.texto(link.formatted(1), link.formatted(2)));

        assertEquals(List.of(new Listado("link_caiu", Severidade.ERRO, "{tentativas} sem link", 2,
                eventos.getFirst().registro().horario())), resultado.listados());
    }

    @Test
    void criticoSemRegraTambemEListado() throws IOException {
        ResultadoAnalise resultado = analisar(
                Fontes.texto("Sep  7 10:00:00 h standalone.sh[1]: 10:00:00,000 FATAL [a] (t) acabou a memória"));

        assertEquals(List.of(new Listado(null, Severidade.CRITICO, "acabou a memória", 1,
                eventos.getFirst().registro().horario())), resultado.listados());
    }

    private ResultadoAnalise analisar(FonteLinhas... fontes) throws IOException {
        return Analisador.analisar(
                RegrasDeExemplo.compilar(), List.of(fontes), LocalDate.parse("2026-09-08"), eventos::add);
    }
}
