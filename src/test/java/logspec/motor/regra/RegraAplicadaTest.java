package logspec.motor.regra;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import logspec.motor.modelo.Regra;
import logspec.motor.modelo.Regra.SeveridadeRegra;
import logspec.motor.modelo.Severidade;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RegraAplicadaTest {

    @ParameterizedTest
    @CsvSource({
        "CRITICO, INFO, CRITICO", "ERRO, , ERRO", "AVISO, CRITICO, AVISO", "INFO, ERRO, INFO",
        "DO_NIVEL, CRITICO, CRITICO", "DO_NIVEL, AVISO, AVISO", "DO_NIVEL, , INFO"
    })
    void severidade(SeveridadeRegra daRegra, Severidade doNivel, Severidade esperada) {
        Regra regra = new Regra("a", "R", null, "C", daRegra, Regra.Prioridade.ALTA, null, null, List.of(), null);

        assertEquals(esperada, new RegraAplicada(regra, Map.of()).severidade(doNivel));
    }
}
