package logspec.motor.heartbeat;

import static logspec.motor.Eventos.em;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.LongStream;
import logspec.motor.ConjuntoRegrasCompilado;
import logspec.motor.agrupamento.Agrupador;
import logspec.motor.leitura.FonteLinhas;
import logspec.motor.leitura.LeitorRegistros;
import logspec.regras.LeitorRegras;
import org.junit.jupiter.api.Test;

class SugestaoIntervaloTest {

    @Test
    void gpioDoExemploFicaEntre11E12Segundos() throws IOException {
        ConjuntoRegrasCompilado regras = ConjuntoRegrasCompilado.compilar(
                new LeitorRegras().ler(Files.readString(Path.of("examples/orangepi.regras.json"))));
        List<LocalDateTime> horarios = new ArrayList<>();
        Agrupador agrupador = new Agrupador(regras, evento -> {
            if ("gpio_leitura".equals(evento.regra())) {
                horarios.add(evento.registro().horario());
            }
        });
        LeitorRegistros.ler(List.of(FonteLinhas.deArquivo(Path.of("examples/syslog-orangepi.log"))),
                LocalDate.parse("2026-09-08"), agrupador::receber);
        agrupador.concluir();

        double intervalo = SugestaoIntervalo.sugerir(List.of(horarios)).orElseThrow().intervaloSegundos();

        assertTrue(intervalo >= 11 && intervalo <= 12, () -> "sugeriu " + intervalo);
    }

    @Test
    void umBuracoNaoMudaASugestao() {
        assertEquals(Optional.of(new SugestaoIntervalo(10, 5)), sugerir(serie(0, 10, 20, 500, 510)));
    }

    @Test
    void medicaoMostraOsExtremosEQuantasVirariamFalha() {
        assertEquals(Optional.of(new SugestaoIntervalo.Medicao(new SugestaoIntervalo(10, 5), 9, 480, 5, 1)),
                SugestaoIntervalo.medir(List.of(serie(0, 10, 20, 500, 510, 519))));
        assertEquals(0, SugestaoIntervalo.medir(List.of(serie(0, 10, 20, 35))).orElseThrow().acimaDoLimite());
    }

    @Test
    void quantidadeParUsaAMediaDasDuasDoMeio() {
        assertEquals(Optional.of(new SugestaoIntervalo(11.5, 5.75)), sugerir(serie(0, 11, 23)));
    }

    @Test
    void toleranciaTemMinimoDe2Segundos() {
        assertEquals(Optional.of(new SugestaoIntervalo(1, 2)), sugerir(serie(0, 1, 2, 3)));
    }

    @Test
    void relogioQueVoltaFicaDeFora() {
        assertEquals(Optional.of(new SugestaoIntervalo(10, 5)), sugerir(serie(100, 110, 50, 60)));
    }

    @Test
    void seriesNaoSeMisturam() {
        assertEquals(Optional.of(new SugestaoIntervalo(10, 5)), sugerir(serie(0, 10, 20), serie(3, 13, 23)));
    }

    @Test
    void semDistanciasUteisNaoHaSugestao() {
        assertEquals(Optional.empty(), sugerir());
        assertEquals(Optional.empty(), sugerir(serie(1), serie(5)));
        assertEquals(Optional.empty(), sugerir(serie(1, 1, 1)));
    }

    @SafeVarargs
    private static Optional<SugestaoIntervalo> sugerir(List<LocalDateTime>... series) {
        return SugestaoIntervalo.sugerir(List.of(series));
    }

    private static List<LocalDateTime> serie(long... segundos) {
        return LongStream.of(segundos).mapToObj(s -> em(s)).toList();
    }
}
