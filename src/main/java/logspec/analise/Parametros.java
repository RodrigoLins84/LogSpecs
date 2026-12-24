package logspec.analise;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import logspec.erros.ErroApi;

/** Lê parâmetros em texto. O JAX-RS responderia 404 a um valor inválido, sem dizer qual. */
final class Parametros {

    private Parametros() {
    }

    static UUID uuid(String nome, String valor) {
        try {
            return UUID.fromString(exigir(nome, valor));
        } catch (IllegalArgumentException e) {
            throw ErroApi.pedidoInvalido("\"" + nome + "\" não é um UUID: " + valor);
        }
    }

    static LocalDate data(String nome, String valor) {
        try {
            return LocalDate.parse(exigir(nome, valor));
        } catch (DateTimeException e) {
            throw ErroApi.pedidoInvalido("\"" + nome + "\" não é uma data AAAA-MM-DD: " + valor);
        }
    }

    /** @return nulo se o parâmetro não vier */
    static LocalDateTime horario(String nome, String valor) {
        try {
            return valor == null || valor.isEmpty() ? null : LocalDateTime.parse(valor);
        } catch (DateTimeException e) {
            throw ErroApi.pedidoInvalido("\"" + nome + "\" não é um horário AAAA-MM-DDTHH:MM:SS: " + valor);
        }
    }

    static int inteiro(String nome, String valor, int padrao, int minimo, int maximo) {
        if (valor == null || valor.isEmpty()) {
            return padrao;
        }
        try {
            int numero = Integer.parseInt(valor);
            if (numero >= minimo && numero <= maximo) {
                return numero;
            }
        } catch (NumberFormatException e) {
            // cai na mensagem abaixo
        }
        throw ErroApi.pedidoInvalido("\"" + nome + "\" precisa ser um número de " + minimo + " a " + maximo);
    }

    /** @return falso se o parâmetro não vier */
    static boolean logico(String nome, String valor) {
        return switch (valor == null ? "" : valor) {
            case "true" -> true;
            case "false", "" -> false;
            default -> throw ErroApi.pedidoInvalido("\"" + nome + "\" precisa ser true ou false");
        };
    }

    private static String exigir(String nome, String valor) {
        if (valor == null || valor.isBlank()) {
            throw ErroApi.pedidoInvalido("Falta o campo \"" + nome + "\"");
        }
        return valor;
    }
}
