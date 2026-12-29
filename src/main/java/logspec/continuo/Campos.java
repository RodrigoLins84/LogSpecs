package logspec.continuo;

import java.time.LocalDateTime;
import logspec.erros.ErroApi;

/** Conferência dos textos de um cadastro. O erro diz qual é o campo. */
final class Campos {

    private Campos() {
    }

    /** @return o texto sem espaços nas pontas */
    static String obrigatorio(String campo, String rotulo, String valor, int maximo) {
        if (valor == null || valor.isBlank()) {
            throw ErroApi.campoInvalido(campo, "Informe " + rotulo);
        }
        return conferido(campo, valor, maximo, false);
    }

    /** @return nulo se estiver em branco. Pode ter várias linhas */
    static String opcional(String campo, String valor, int maximo) {
        return valor == null || valor.isBlank() ? null : conferido(campo, valor, maximo, true);
    }

    private static String conferido(String campo, String valor, int maximo, boolean variasLinhas) {
        String texto = valor.strip();
        if (texto.length() > maximo) {
            throw ErroApi.campoInvalido(campo, "O limite é de " + maximo + " caracteres");
        }
        if (texto.chars().anyMatch(c -> Character.isISOControl(c)
                && !(variasLinhas && (c == '\n' || c == '\r' || c == '\t')))) {
            throw ErroApi.campoInvalido(campo, "Há um caractere de controle, que não é aceito");
        }
        return texto;
    }

    /** O PostgreSQL não guarda todos os anos que o Java lê. */
    static void ano(String campo, LocalDateTime data) {
        if (data.getYear() < 1970 || data.getYear() > 9999) {
            throw ErroApi.campoInvalido(campo, "O ano precisa estar entre 1970 e 9999");
        }
    }
}
