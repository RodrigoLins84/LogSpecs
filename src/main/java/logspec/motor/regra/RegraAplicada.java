package logspec.motor.regra;

import java.util.Map;
import logspec.motor.modelo.Regra;
import logspec.motor.modelo.Severidade;

/**
 * Regra que casou com uma mensagem.
 *
 * @param campos variáveis do padrão da regra
 */
public record RegraAplicada(Regra regra, Map<String, String> campos) {

    /**
     * A severidade fixa da regra ou, com {@code DO_NIVEL}, a do cabeçalho interno.
     *
     * @param doNivel nula se o log não tiver nível ou se ele estiver fora da tabela; nesse caso vale {@code INFO}
     */
    public Severidade severidade(Severidade doNivel) {
        return switch (regra.severidade()) {
            case CRITICO -> Severidade.CRITICO;
            case ERRO -> Severidade.ERRO;
            case AVISO -> Severidade.AVISO;
            case INFO -> Severidade.INFO;
            case DO_NIVEL -> doNivel == null ? Severidade.INFO : doNivel;
        };
    }
}
