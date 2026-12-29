package logspec.motor.leitura;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class DatadorDeLinhasTest {

    @Test
    void viradaDeAnoDoExemplo() throws IOException {
        List<String> linhas = Files.readAllLines(Path.of("examples/syslog-virada-de-ano.log"));

        assertEquals(List.of("2026-12-31T23:59:30", "2026-12-31T23:59:59", "2027-01-01T00:00:30"),
                datar("2026-12-31T23:59:30", linhas.toArray(String[]::new)));
    }

    @Test
    void variasViradasESoUmaVoltaPorLinhaForaDeOrdem() {
        assertEquals(List.of("2025-01-01T00:00", "2024-12-31T23:59:59", "2025-01-01T00:00:01", "2025-07-01T00:00",
                "2025-12-01T00:00", "2026-01-01T00:00"),
                datar("2024-12-31T00:00", "Jan  1 00:00:00 h p: a", "Dec 31 23:59:59 h p: b", "Jan  1 00:00:01 h p: c",
                        "Jul  1 00:00:00 h p: d", "Dec  1 00:00:00 h p: e", "Jan  1 00:00:00 h p: f"));
    }

    /** Janeiro a julho são exatos 6 meses, que ainda não contam. */
    @Test
    void seisMesesNaoSaoVirada() {
        assertEquals(List.of("2026-07-01T00:00", "2026-01-01T00:00", "2025-08-01T00:00"),
                datar("2026-01-01T00:00", "Jul  1 00:00:00 h p: a", "Jan  1 00:00:00 h p: b", "Aug  1 00:00:00 h p: c"));
    }

    @Test
    void linhaSemCabecalhoRecebeOHorarioDaAnterior() {
        assertEquals(List.of("2026-09-01T10:00", "2026-09-07T21:40:01", "2026-09-07T21:40:01", "2026-09-07T21:40:01",
                "2026-09-07T21:40:01"),
                datar("2026-09-01T10:00", "\tat a.B.c(B.java:1)", "Sep  7 21:40:01 h p: a", "", "Sep 31 00:00:00 h p: b",
                        "Sep  8 25:00:00 h p: c"));
    }

    @Test
    void linhaIsoTrazOAnoEValeParaAProxima() {
        assertEquals(List.of("2020-12-31T23:00:00.101532", "2021-01-01T00:00"),
                datar("2026-09-01T10:00", "2020-12-31T23:00:00.101532-03:00 h p: a", "Jan  1 00:00:00 h p: b"));
    }

    @Test
    void diaBissextoSoEmAnoBissexto() {
        assertEquals(List.of("2028-02-29T10:00"), datar("2028-02-28T00:00", "Feb 29 10:00:00 h p: a"));
        assertEquals(List.of("2026-02-28T00:00", "2026-03-01T00:00"),
                datar("2026-02-28T00:00", "Feb 29 10:00:00 h p: a", "Mar  1 00:00:00 h p: b"));
    }

    @Test
    void coresNaoEscondemOCabecalho() {
        assertEquals(List.of("2026-09-07T21:40:01"), datar("2026-09-01T10:00", "#033[32mSep  7 21:40:01 h p: a"));
    }

    @Test
    void osMesmosHorariosDaAnaliseDoArquivoInteiro() throws IOException {
        Path exemplo = Path.of("examples/syslog-orangepi.log");
        List<LocalDateTime> daAnalise = new ArrayList<>();
        LeitorRegistros.ler(List.of(FonteLinhas.deArquivo(exemplo)), LocalDate.of(2026, 9, 8), registro -> {
            daAnalise.add(registro.horario());
            registro.continuacoes().forEach(c -> daAnalise.add(registro.horario()));
        });
        DatadorDeLinhas datador = new DatadorDeLinhas(daAnalise.getFirst());

        assertEquals(daAnalise, Files.readAllLines(exemplo).stream().map(datador::datar).toList());
    }

    private static List<String> datar(String anterior, String... linhas) {
        DatadorDeLinhas datador = new DatadorDeLinhas(LocalDateTime.parse(anterior));
        return Stream.of(linhas).map(datador::datar).map(LocalDateTime::toString).toList();
    }
}
