package logspec.enviador;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.MonthDay;
import java.time.Year;
import java.util.HashSet;
import java.util.Set;

/**
 * Descobre a data da primeira linha, com o ano, a partir da última: recebe todas as linhas na ordem, conta as viradas
 * de ano e as desconta da data de hoje. Se uma linha trouxer o ano, vale ele.
 */
final class DataDeReferencia {

    private static final MonthDay DIA_BISSEXTO = MonthDay.of(2, 29);
    /** Maior distância entre dois anos bissextos seguidos (1896 a 1904). */
    private static final int MAX_ANOS_ATE_BISSEXTO = 8;

    private final Set<Integer> viradasComDiaBissexto = new HashSet<>();
    private MonthDay primeiroDia;
    private LocalTime primeiraHora;
    private MonthDay ultimoDia;
    private int viradas;
    private LocalDateTime comAno;

    /** @return falso se as próximas linhas já não importam */
    boolean observar(String linha) {
        Datador.Momento momento = Datador.momento(linha);
        if (momento == null) {
            return true;
        }
        boolean temAno = momento.completo() != null;
        MonthDay dia = temAno ? MonthDay.from(momento.completo()) : momento.dia();
        if (ultimoDia != null) {
            viradas += Datador.virada(ultimoDia.getMonth(), dia.getMonth());
        }
        ultimoDia = dia;
        if (temAno) {
            comAno = momento.completo();
            return false;
        }
        if (primeiroDia == null) {
            primeiroDia = dia;
            primeiraHora = momento.hora();
        }
        if (dia.equals(DIA_BISSEXTO)) {
            viradasComDiaBissexto.add(viradas);
        }
        return true;
    }

    /** A última linha recebe o maior ano que não passe de hoje mais um dia, como nas análises do servidor. */
    LocalDateTime concluir(LocalDateTime agora) {
        if (primeiroDia == null) {
            return comAno != null ? comAno : agora;
        }
        if (comAno != null) {
            return primeiroDia.atYear(comAno.getYear() - viradas).atTime(primeiraHora);
        }
        LocalDate limite = agora.toLocalDate().plusDays(1);
        int maiorAno = ultimoDia.atYear(limite.getYear()).isAfter(limite) ? limite.getYear() - 1 : limite.getYear();
        return primeiroDia.atYear(comDiasBissextosValidos(maiorAno - viradas)).atTime(primeiraHora);
    }

    private int comDiasBissextosValidos(int maiorAnoInicial) {
        for (int ano = maiorAnoInicial; ano >= maiorAnoInicial - MAX_ANOS_ATE_BISSEXTO; ano--) {
            int candidato = ano;
            if (viradasComDiaBissexto.stream().allMatch(v -> Year.isLeap(candidato + v))) {
                return candidato;
            }
        }
        return maiorAnoInicial;
    }
}
