package logspec.motor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import logspec.motor.modelo.ConjuntoRegras;
import logspec.motor.modelo.Elemento;
import logspec.motor.modelo.Formato;
import logspec.motor.modelo.Regra;
import logspec.motor.validacao.Problema;
import org.junit.jupiter.api.Test;

class ConjuntoRegrasCompiladoTest {

    private static final Elemento TEXTO = new Elemento.Variavel("t", Formato.TEXTO, null);

    @Test
    void recusaRegrasComErros() {
        RegrasInvalidasException erro = assertThrows(RegrasInvalidasException.class,
                () -> ConjuntoRegrasCompilado.compilar(conjunto(regra("a", TEXTO, TEXTO))));

        assertEquals(List.of(Problema.Codigo.VARIAVEL_REPETIDA),
                erro.problemas().stream().map(Problema::codigo).toList());
    }

    @Test
    void avisoNaoImpede() {
        ConjuntoRegras comAviso = conjunto(regra("a", TEXTO), regra("b", new Elemento.Fixo("x")));

        assertEquals(comAviso, ConjuntoRegrasCompilado.compilar(comAviso).conjunto());
    }

    private static ConjuntoRegras conjunto(Regra... regras) {
        return new ConjuntoRegras("1.0", "n", null, null, null, List.of(regras), null, null);
    }

    private static Regra regra(String id, Elemento... padrao) {
        return new Regra(id, "R", null, "C", Regra.SeveridadeRegra.INFO, Regra.Prioridade.NORMAL, null, null,
                List.of(padrao), null);
    }
}
