package logspec.enviador;

import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.Month;
import java.time.MonthDay;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Data as linhas como o servidor. É uma cópia de {@code DatadorDeLinhas}, {@code CabecalhoSyslog} e {@code Limpeza} do
 * motor, que é Java 21 e não roda nas máquinas: mudou lá, mude aqui. Só serve para a data de referência e para achar o
 * ponto de retomada; quem decide a data gravada é o servidor.
 */
final class Datador {

    /** Horário escrito em uma linha: com o ano ({@code completo}) ou só com dia e hora. */
    static final class Momento {
        private final LocalDateTime completo;
        private final MonthDay dia;
        private final LocalTime hora;

        private Momento(LocalDateTime completo, MonthDay dia, LocalTime hora) {
            this.completo = completo;
            this.dia = dia;
            this.hora = hora;
        }

        /** @return nulo se a linha não traz o ano */
        LocalDateTime completo() {
            return completo;
        }

        MonthDay dia() {
            return dia;
        }

        LocalTime hora() {
            return hora;
        }
    }

    private static final Pattern COR_ANSI = Pattern.compile("(?:\u001B|#033)\\[[0-9;]*m");
    private static final Pattern TRADICIONAL = Pattern.compile(
            "([A-Z][a-z]{2}) {1,2}(\\d{1,2}) (\\d{2}):(\\d{2}):(\\d{2}) \\S+ [^\\s\\[:]+(?:\\[\\d+\\])?:.*",
            Pattern.DOTALL);
    private static final Pattern ISO = Pattern.compile(
            "(\\d{4}-\\d{2}-\\d{2}T\\S+) \\S+ [^\\s\\[:]+(?:\\[\\d+\\])?:.*", Pattern.DOTALL);
    private static final List<String> MESES = List.of(
            "Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec");
    private static final int MESES_DE_UMA_VIRADA = 6;

    private LocalDateTime anterior;

    /** @param anterior horário da linha que veio antes da próxima, já com o ano */
    Datador(LocalDateTime anterior) {
        this.anterior = anterior;
    }

    LocalDateTime datar(String linha) {
        Momento momento = momento(linha);
        if (momento != null && momento.completo() != null) {
            anterior = momento.completo();
        } else if (momento != null) {
            int ano = anterior.getYear() + virada(anterior.getMonth(), momento.dia().getMonth());
            if (momento.dia().isValidYear(ano)) {
                anterior = momento.dia().atYear(ano).atTime(momento.hora());
            }
        }
        return anterior;
    }

    /** @return 1 se passar de um mês ao outro for virada de ano, -1 se for volta ao ano anterior, ou 0 */
    static int virada(Month anterior, Month atual) {
        int queda = anterior.getValue() - atual.getValue();
        return queda > MESES_DE_UMA_VIRADA ? 1 : queda < -MESES_DE_UMA_VIRADA ? -1 : 0;
    }

    /** @return nulo se a linha não tiver cabeçalho ou se a data for impossível */
    static Momento momento(String linha) {
        String limpa = linha;
        if (limpa.indexOf('\u001B') >= 0 || limpa.contains("#033")) {
            limpa = COR_ANSI.matcher(limpa).replaceAll("");
        }
        limpa = limpa.replace("#011", "\t").replace('\0', '\uFFFD');
        try {
            Matcher m = TRADICIONAL.matcher(limpa);
            if (m.matches()) {
                int mes = MESES.indexOf(m.group(1)) + 1;
                return mes == 0 ? null : new Momento(null, MonthDay.of(mes, Integer.parseInt(m.group(2))),
                        LocalTime.of(Integer.parseInt(m.group(3)), Integer.parseInt(m.group(4)),
                                Integer.parseInt(m.group(5))));
            }
            m = ISO.matcher(limpa);
            return m.matches()
                    ? new Momento(LocalDateTime.parse(m.group(1), DateTimeFormatter.ISO_DATE_TIME), null, null) : null;
        } catch (DateTimeException e) {
            return null;
        }
    }
}
