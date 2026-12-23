package logspec.motor.padrao;

import com.google.re2j.Matcher;
import com.google.re2j.Pattern;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Padrão pronto para uso. Imutável, pode ser compartilhado entre threads. */
public final class PadraoCompilado {

    private final Pattern expressao;
    private final List<String> variaveis;

    /** A variável de índice {@code i} é o grupo de captura {@code i + 1}. */
    PadraoCompilado(Pattern expressao, List<String> variaveis) {
        this.expressao = expressao;
        this.variaveis = List.copyOf(variaveis);
    }

    public Optional<Casamento> casar(String texto) {
        Matcher matcher = expressao.matcher(texto);
        if (!matcher.find()) {
            return Optional.empty();
        }
        Map<String, String> campos = new LinkedHashMap<>();
        for (int i = 0; i < variaveis.size(); i++) {
            String valor = matcher.group(i + 1);
            if (valor != null) {
                campos.put(variaveis.get(i), valor);
            }
        }
        return Optional.of(new Casamento(Collections.unmodifiableMap(campos), matcher.end()));
    }

    /** Nomes das variáveis, na ordem do padrão. */
    public List<String> variaveis() {
        return variaveis;
    }

    /** Expressão RE2 gerada. */
    public String expressao() {
        return expressao.pattern();
    }
}
