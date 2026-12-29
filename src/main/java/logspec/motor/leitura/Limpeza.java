package logspec.motor.leitura;

import java.util.regex.Pattern;

/** Desfaz o que o rsyslog e o terminal acrescentam ao texto e troca o caractere nulo por {@code \uFFFD}. */
public final class Limpeza {

    private static final Pattern COR_ANSI = Pattern.compile("(?:\u001B|#033)\\[[0-9;]*m");

    private Limpeza() {
    }

    public static String limpar(String linha) {
        String limpa = linha;
        if (limpa.indexOf('\u001B') >= 0 || limpa.contains("#033")) {
            limpa = COR_ANSI.matcher(limpa).replaceAll("");
        }
        // O disco pode deixar bytes zerados no log depois de uma queda de energia. O PostgreSQL não os aceita.
        return limpa.replace("#011", "\t").replace('\0', '\uFFFD');
    }
}
