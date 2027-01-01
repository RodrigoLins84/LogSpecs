package logspec.motor.leitura;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Junta a cada linha com cabeçalho do syslog as linhas sem cabeçalho que vêm depois dela. */
final class MontadorDeRegistros {

    private static final Pattern REPETIDA = Pattern.compile(
            "message repeated ([1-9]\\d{0,8}) times: \\[ ?(.*)\\]\\s*", Pattern.DOTALL);

    private final Consumer<Registro> saida;
    private Registro pendente;
    private final List<Linha> continuacoes = new ArrayList<>();

    MontadorDeRegistros(Consumer<Registro> saida) {
        this.saida = saida;
    }

    /**
     * @param datar vazio se a data não existe no ano do log; a linha então conta como sem cabeçalho
     * @return falso se a linha não tem cabeçalho nem um registro antes dela, e por isso ficou de fora
     */
    boolean receber(Linha linha, Function<CabecalhoSyslog.Momento, Optional<LocalDateTime>> datar) {
        Optional<Registro> registro = CabecalhoSyslog.ler(linha.texto())
                .flatMap(c -> datar.apply(c.momento()).map(horario -> registro(linha, c, horario)));
        if (registro.isPresent()) {
            liberar();
            pendente = registro.get();
        } else if (pendente != null) {
            continuacoes.add(linha);
        } else {
            return false;
        }
        return true;
    }

    /** O registro que ainda pode receber linhas, ou nulo. */
    Registro pendente() {
        return pendente;
    }

    /** Entrega o registro pendente, que não recebe mais nada. */
    void liberar() {
        if (pendente == null) {
            return;
        }
        Registro pronto = continuacoes.isEmpty() ? pendente : comContinuacoes(pendente);
        pendente = null;
        continuacoes.clear();
        saida.accept(pronto);
    }

    /** O texto de {@link Registro#corpo}, sem datar a linha. */
    static String corpo(CabecalhoSyslog cabecalho) {
        Matcher repetida = REPETIDA.matcher(cabecalho.corpo());
        return repetida.matches() ? repetida.group(2) : cabecalho.corpo();
    }

    private static Registro registro(Linha linha, CabecalhoSyslog cabecalho, LocalDateTime horario) {
        Matcher repetida = REPETIDA.matcher(cabecalho.corpo());
        boolean repete = repetida.matches();
        return new Registro(linha.arquivo(), linha.numero(), horario,
                cabecalho.host(), cabecalho.processo(), cabecalho.pid(),
                repete ? repetida.group(2) : cabecalho.corpo(),
                repete ? Integer.parseInt(repetida.group(1)) : 1,
                List.of());
    }

    private Registro comContinuacoes(Registro r) {
        return new Registro(r.arquivo(), r.linha(), r.horario(), r.host(), r.processo(), r.pid(),
                r.corpo(), r.repeticoes(), continuacoes);
    }
}
