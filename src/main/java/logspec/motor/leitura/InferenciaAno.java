package logspec.motor.leitura;

import java.time.LocalDate;
import java.time.Month;
import java.time.MonthDay;
import java.time.Year;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

/**
 * Descobre o ano das linhas tradicionais. Primeiro {@link #observar} recebe todas as datas, na ordem do log;
 * depois de {@link #concluir}, {@link #datar} recebe as mesmas datas outra vez e devolve cada uma com o ano.
 */
final class InferenciaAno {

    private static final MonthDay DIA_BISSEXTO = MonthDay.of(2, 29);
    /** Maior distância entre dois anos bissextos seguidos (1896 a 1904). */
    private static final int MAX_ANOS_ATE_BISSEXTO = 8;

    private static final int MESES_DE_UMA_VIRADA = 6;

    private final Set<Integer> viradasComDiaBissexto = new HashSet<>();
    private ContadorViradas contador = new ContadorViradas();
    private MonthDay ultima;
    private int anoInicial;

    void observar(MonthDay dia) {
        int viradas = contador.avancar(dia);
        if (dia.equals(DIA_BISSEXTO)) {
            viradasComDiaBissexto.add(viradas);
        }
        ultima = dia;
    }

    /** A última linha recebe o maior ano que não passe da data de referência mais um dia. */
    void concluir(LocalDate dataReferencia) {
        if (ultima != null) {
            LocalDate limite = dataReferencia.plusDays(1);
            // atYear troca 29/02 por 28/02 em ano não bissexto, o que não muda a comparação com o limite.
            int maiorAno = ultima.atYear(limite.getYear()).isAfter(limite) ? limite.getYear() - 1 : limite.getYear();
            anoInicial = comDiasBissextosValidos(maiorAno - contador.viradas);
        }
        contador = new ContadorViradas();
    }

    /** Vazio só para um 29/02 que nenhum ano próximo torna possível junto com o resto do log. */
    Optional<LocalDate> datar(MonthDay dia) {
        int ano = anoInicial + contador.avancar(dia);
        return dia.isValidYear(ano) ? Optional.of(dia.atYear(ano)) : Optional.empty();
    }

    /** @return 1 se passar de um mês ao outro for virada de ano, -1 se for volta ao ano anterior, ou 0 */
    static int virada(Month anterior, Month atual) {
        int queda = anterior.getValue() - atual.getValue();
        return queda > MESES_DE_UMA_VIRADA ? 1 : queda < -MESES_DE_UMA_VIRADA ? -1 : 0;
    }

    private int comDiasBissextosValidos(int maiorAnoInicial) {
        for (int ano = maiorAnoInicial; ano >= maiorAnoInicial - MAX_ANOS_ATE_BISSEXTO; ano--) {
            int candidato = ano;
            if (viradasComDiaBissexto.stream().allMatch(viradas -> Year.isLeap(candidato + viradas))) {
                return candidato;
            }
        }
        return maiorAnoInicial;
    }

    private static final class ContadorViradas {

        private MonthDay anterior;
        private int viradas;

        int avancar(MonthDay dia) {
            if (anterior != null) {
                viradas += virada(anterior.getMonth(), dia.getMonth());
            }
            anterior = dia;
            return viradas;
        }
    }
}
