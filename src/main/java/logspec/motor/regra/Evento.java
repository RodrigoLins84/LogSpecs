package logspec.motor.regra;

import java.util.Map;
import logspec.motor.leitura.Registro;
import logspec.motor.modelo.Severidade;

/**
 * Registro classificado.
 *
 * @param mensagem corpo sem o cabeçalho interno
 * @param nivel nível como está no log, ou nulo
 * @param regra id da regra que casou, ou nulo se nenhuma casou
 * @param categoria a da regra, ou {@link #NAO_RECONHECIDO}
 * @param campos variáveis do padrão da regra
 */
public record Evento(
        Registro registro,
        String mensagem,
        String nivel,
        String regra,
        String categoria,
        Severidade severidade,
        Map<String, String> campos) {

    public static final String NAO_RECONHECIDO = "NAO_RECONHECIDO";

    public boolean reconhecido() {
        return regra != null;
    }
}
