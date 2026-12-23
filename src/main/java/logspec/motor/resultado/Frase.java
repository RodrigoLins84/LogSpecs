package logspec.motor.resultado;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Troca cada {@code {variavel}} de uma frase pelo campo do evento. */
final class Frase {

    private static final Pattern VARIAVEL = Pattern.compile("\\{([^{}]*)}");

    private Frase() {
    }

    /** Uma passada só: um valor do log que contenha chaves não é trocado de novo. Campo ausente vira {@code ?}. */
    static String montar(String frase, Map<String, String> campos) {
        return VARIAVEL.matcher(frase).replaceAll(
                m -> Matcher.quoteReplacement(campos.getOrDefault(m.group(1), "?")));
    }
}
