package logspec.motor.regra;

import java.util.Map;
import logspec.motor.modelo.Regra;

/**
 * Regra que casou com uma mensagem.
 *
 * @param campos variáveis do padrão da regra
 */
public record RegraAplicada(Regra regra, Map<String, String> campos) {
}
