package logspec.motor;

import java.util.List;
import java.util.stream.Collectors;
import logspec.motor.validacao.Problema;

/** Tentativa de compilar um conjunto de regras com erros. */
public class RegrasInvalidasException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final transient List<Problema> problemas;

    public RegrasInvalidasException(List<Problema> problemas) {
        super(problemas.stream()
                .map(p -> p.caminho() + ": " + p.mensagem() + " (" + p.codigo() + ")")
                .collect(Collectors.joining("; ")));
        this.problemas = List.copyOf(problemas);
    }

    public List<Problema> problemas() {
        return problemas;
    }
}
