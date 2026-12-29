package logspec.enviador;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class DataDeReferenciaTest {

    private static final LocalDateTime HOJE = LocalDateTime.parse("2026-12-29T10:00:00");

    @Test
    void contaAsViradasParaTras() {
        assertEquals("2026-12-29T09:00", referencia("Dec 29 09:00:00 h a: x"));
        // Um relógio um pouco adiantado não joga o log para o ano passado.
        assertEquals("2026-12-30T09:00", referencia("Dec 30 09:00:00 h a: x"));
        assertEquals("2025-12-31T09:00", referencia("Dec 31 09:00:00 h a: x"));
        assertEquals("2024-11-05T01:02:03", referencia("sem data", "Nov  5 01:02:03 h a: x", "Mar  1 00:00:00 h a: x",
                "Aug  1 00:00:00 h a[1]: x", "Jan  1 00:00:00 h a: x", "Jun  1 00:00:00 h a: x"));
    }

    @Test
    void linhaForaDeOrdemNaViradaNaoContaDuasVezes() {
        assertEquals("2025-12-31T23:59:58", referencia("Dec 31 23:59:58 h a: x", "Jan  1 00:00:00 h a: x",
                "Dec 31 23:59:59 h a: x", "Jan  1 00:00:01 h a: x"));
    }

    @Test
    void diaBissextoLimitaOAno() {
        assertEquals("2024-02-29T00:00", referencia("Feb 29 00:00:00 h a: x"));
        assertEquals("2023-12-01T00:00", referencia("Dec  1 00:00:00 h a: x", "Feb 29 00:00:00 h a: x"));
    }

    @Test
    void linhaComAnoVale() {
        assertEquals("2020-03-01T01:00", referencia("2020-03-01T01:00:00-03:00 h a: x", "Jan  1 00:00:00 h a: x"));
        assertEquals("2020-12-30T00:00", referencia("Dec 30 00:00:00 h a: x", "2021-01-02T00:00:00Z h a: x"));
    }

    @Test
    void semNenhumaDataValeAgora() {
        assertEquals(HOJE.toString(), referencia("nada", "Xxx  1 00:00:00 h a: x", "Feb 31 00:00:00 h a: x"));
    }

    @Test
    void datadorContinuaDaLinhaAnterior() {
        Datador datador = new Datador(LocalDateTime.parse("2025-12-31T23:00:00"));
        assertEquals(List.of("2026-01-01T00:00", "2026-01-01T00:00", "2025-12-31T23:59", "2027-05-01T00:00",
                "2027-05-01T00:00"),
                List.of("\u001B[1mJan  1 00:00:00 h a: x", "Feb 29 00:00:00 h a: x", "Dec 31 23:59:00 h a: x",
                        "2027-05-01T00:00:00 h a: x", "continuação").stream()
                        .map(l -> datador.datar(l).toString()).toList());
    }

    private static String referencia(String... linhas) {
        DataDeReferencia referencia = new DataDeReferencia();
        for (String linha : linhas) {
            if (!referencia.observar(linha)) {
                break;
            }
        }
        return referencia.concluir(HOJE).toString();
    }
}
