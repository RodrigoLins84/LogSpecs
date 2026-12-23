package logspec.motor.agrupamento;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDateTime;
import java.util.List;
import logspec.motor.leitura.Registro;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class OrigemTest {

    @ParameterizedTest
    @CsvSource({
        "h, p, 1, true", "outro, p, 1, false", "h, outro, 1, false", "h, p, 2, false", "h, p, , false"
    })
    void hostProcessoEPidPrecisamSerIguais(String host, String processo, String pid, boolean mesma) {
        assertEquals(mesma, origem("h", "p", "1").equals(origem(host, processo, pid)));
    }

    @ParameterizedTest
    @CsvSource({"h, kernel, true", "outro, kernel, false"})
    void semPidTambemEOrigem(String host, String processo, boolean mesma) {
        assertEquals(mesma, origem("h", "kernel", null).equals(origem(host, processo, null)));
    }

    private static Origem origem(String host, String processo, String pid) {
        return Origem.de(new Registro(0, 1, LocalDateTime.of(2026, 9, 7, 21, 0), host, processo, pid, "x", 1, List.of()));
    }
}
