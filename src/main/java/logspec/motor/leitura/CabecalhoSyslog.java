package logspec.motor.leitura;

import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.Month;
import java.time.MonthDay;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Cabeçalho do syslog, ainda como está na linha.
 *
 * @param momento horário escrito no log
 * @param pid nulo quando ausente
 */
record CabecalhoSyslog(Momento momento, String host, String processo, String pid, String corpo) {

    sealed interface Momento {
    }

    /** Formato tradicional: falta o ano. */
    record SemAno(MonthDay dia, LocalTime hora) implements Momento {
    }

    /** Formato ISO 8601, no horário local do equipamento. */
    record Completo(LocalDateTime horario) implements Momento {
    }

    // DOTALL: sem ele, o "." do Java pararia em caracteres como U+2028 e a linha pareceria não ter cabeçalho.
    private static final Pattern TRADICIONAL = Pattern.compile(
            "([A-Z][a-z]{2}) {1,2}(\\d{1,2}) (\\d{2}):(\\d{2}):(\\d{2}) (\\S+) ([^\\s\\[:]+)(?:\\[(\\d+)\\])?: ?(.*)",
            Pattern.DOTALL);
    private static final Pattern ISO = Pattern.compile(
            "(\\d{4}-\\d{2}-\\d{2}T\\S+) (\\S+) ([^\\s\\[:]+)(?:\\[(\\d+)\\])?: ?(.*)",
            Pattern.DOTALL);

    private static final List<String> MESES = List.of(
            "Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec");

    /** Vazio se a linha não tiver cabeçalho ou se a data ou a hora forem impossíveis. */
    static Optional<CabecalhoSyslog> ler(String linha) {
        try {
            Matcher tradicional = TRADICIONAL.matcher(linha);
            if (tradicional.matches()) {
                return lerTradicional(tradicional);
            }
            Matcher iso = ISO.matcher(linha);
            if (iso.matches()) {
                LocalDateTime horario = LocalDateTime.parse(iso.group(1), DateTimeFormatter.ISO_DATE_TIME);
                return Optional.of(new CabecalhoSyslog(
                        new Completo(horario), iso.group(2), iso.group(3), iso.group(4), iso.group(5)));
            }
            return Optional.empty();
        } catch (DateTimeException e) {
            return Optional.empty();
        }
    }

    private static Optional<CabecalhoSyslog> lerTradicional(Matcher m) {
        int mes = MESES.indexOf(m.group(1)) + 1;
        if (mes == 0) {
            return Optional.empty();
        }
        MonthDay dia = MonthDay.of(Month.of(mes), Integer.parseInt(m.group(2)));
        LocalTime hora = LocalTime.of(
                Integer.parseInt(m.group(3)), Integer.parseInt(m.group(4)), Integer.parseInt(m.group(5)));
        return Optional.of(new CabecalhoSyslog(
                new SemAno(dia, hora), m.group(6), m.group(7), m.group(8), m.group(9)));
    }
}
