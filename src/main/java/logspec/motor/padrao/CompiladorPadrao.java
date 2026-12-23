package logspec.motor.padrao;

import com.google.re2j.Pattern;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import logspec.motor.modelo.Casar;
import logspec.motor.modelo.Elemento;

/** Converte a lista de elementos de um {@code padrao} em expressão RE2, conforme {@code docs/02-regras-json.md}. */
public final class CompiladorPadrao {

    /** Partes da máscara de {@code data_hora}; as mais longas vêm antes das que são prefixo delas. */
    private static final List<ParteMascara> PARTES_MASCARA = List.of(
            new ParteMascara("yyyy", "\\d{4}"),
            new ParteMascara("MMM", "[A-Za-z]{3}"),
            new ParteMascara("MM", "\\d{2}"),
            new ParteMascara("dd", "[\\d ]\\d"),
            new ParteMascara("HH", "\\d{2}"),
            new ParteMascara("mm", "\\d{2}"),
            new ParteMascara("ss", "\\d{2}"),
            new ParteMascara("SSSSSS", "\\d{6}"),
            new ParteMascara("SSS", "\\d{3}"));

    private final StringBuilder expressao = new StringBuilder();
    private final List<String> variaveis = new ArrayList<>();

    private CompiladorPadrao() {
    }

    /** @throws PadraoInvalidoException se houver variável repetida, máscara ausente ou padrão vazio */
    public static PadraoCompilado compilar(List<Elemento> padrao, Casar casar) {
        CompiladorPadrao compilador = new CompiladorPadrao();
        compilador.sequencia(padrao);
        String corpo = "(?:" + compilador.expressao + ")";
        String completa = switch (casar) {
            case TUDO -> "^\\s*" + corpo + "\\s*$";
            case INICIO -> "^" + corpo;
            case CONTEM -> corpo;
        };
        return new PadraoCompilado(Pattern.compile(completa), compilador.variaveis);
    }

    private void sequencia(List<Elemento> elementos) {
        if (elementos.isEmpty()) {
            throw new PadraoInvalidoException("O padrão não tem elementos");
        }
        elementos.forEach(this::elemento);
    }

    private void elemento(Elemento elemento) {
        switch (elemento) {
            case Elemento.Fixo fixo -> fixo(fixo.texto());
            case Elemento.Variavel variavel -> capturar(variavel.nome(), expressaoDe(variavel));
            case Elemento.UmDe umDe -> umDe(umDe);
            case Elemento.Espaco espaco -> expressao.append("\\s+");
            case Elemento.Opcional opcional -> {
                expressao.append("(?:");
                sequencia(opcional.itens());
                expressao.append(")?");
            }
        }
    }

    private void fixo(String texto) {
        int inicio = 0;
        while (inicio < texto.length()) {
            boolean espaco = ehEspaco(texto.charAt(inicio));
            int fim = inicio + 1;
            while (fim < texto.length() && ehEspaco(texto.charAt(fim)) == espaco) {
                fim++;
            }
            expressao.append(espaco ? "\\s+" : Pattern.quote(texto.substring(inicio, fim)));
            inicio = fim;
        }
    }

    /** Os mesmos caracteres do {@code \s} do RE2. */
    private static boolean ehEspaco(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\f' || c == '\r';
    }

    private void umDe(Elemento.UmDe umDe) {
        if (umDe.valores().isEmpty()) {
            throw new PadraoInvalidoException("O elemento um_de não tem valores");
        }
        String opcoes = umDe.valores().stream()
                .sorted(Comparator.comparingInt(String::length).reversed())
                .map(Pattern::quote)
                .collect(Collectors.joining("|"));
        if (umDe.nome() == null) {
            expressao.append("(?:").append(opcoes).append(')');
        } else {
            capturar(umDe.nome(), opcoes);
        }
    }

    private void capturar(String nome, String conteudo) {
        if (variaveis.contains(nome)) {
            throw new PadraoInvalidoException("A variável \"" + nome + "\" aparece mais de uma vez no padrão");
        }
        variaveis.add(nome);
        expressao.append('(').append(conteudo).append(')');
    }

    private static String expressaoDe(Elemento.Variavel variavel) {
        return switch (variavel.formato()) {
            case INTEIRO -> "-?\\d+";
            case DECIMAL -> "-?\\d+(?:\\.\\d+)?";
            case PALAVRA -> "[^\\s\\[\\]]+";
            case TEXTO -> ".*?";
            case IP -> "(?:\\d{1,3}(?:\\.\\d{1,3}){3}|[0-9A-Fa-f:]*:[0-9A-Fa-f:]+)";
            case CAMINHO -> "\\S+";
            case DURACAO -> "\\d+(?:\\.\\d+)?\\s?(?:ms|us|s|min|m|h)";
            case HEXADECIMAL -> "(?:0x)?[0-9A-Fa-f]+";
            case CLASSE_JAVA -> "(?:[A-Za-z_$][\\w$]*\\.)+[A-Z][\\w$]*";
            case DATA_HORA -> dataHora(variavel);
        };
    }

    private static String dataHora(Elemento.Variavel variavel) {
        String mascara = variavel.mascara();
        if (mascara == null || mascara.isEmpty()) {
            throw new PadraoInvalidoException("A variável \"" + variavel.nome() + "\" é data_hora e precisa de mascara");
        }
        StringBuilder resultado = new StringBuilder();
        int posicao = 0;
        while (posicao < mascara.length()) {
            ParteMascara parte = parteEm(mascara, posicao);
            if (parte == null) {
                resultado.append(Pattern.quote(mascara.substring(posicao, posicao + 1)));
                posicao++;
            } else {
                resultado.append(parte.expressao());
                posicao += parte.simbolo().length();
            }
        }
        return resultado.toString();
    }

    private static ParteMascara parteEm(String mascara, int posicao) {
        for (ParteMascara parte : PARTES_MASCARA) {
            if (mascara.startsWith(parte.simbolo(), posicao)) {
                return parte;
            }
        }
        return null;
    }

    private record ParteMascara(String simbolo, String expressao) {
    }
}
