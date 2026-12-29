package logspec.motor.leitura;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.MonthDay;
import java.util.Objects;

/**
 * Põe data nas linhas de um log que chega aos poucos. Ao contrário de {@link InferenciaAno}, que olha o log inteiro e
 * parte da última linha, aqui o ano de cada linha vem da anterior. Assim, dividir o log em partes não muda o resultado.
 */
public final class DatadorDeLinhas {

    private LocalDateTime anterior;

    /** @param anterior horário da linha que veio antes da próxima, já com o ano */
    public DatadorDeLinhas(LocalDateTime anterior) {
        this.anterior = Objects.requireNonNull(anterior);
    }

    /** @return o horário da linha. Sem cabeçalho, ou com uma data que não existe naquele ano, é o da anterior */
    public LocalDateTime datar(String linha) {
        CabecalhoSyslog.ler(Limpeza.limpar(linha)).ifPresent(cabecalho -> anterior = horario(cabecalho.momento()));
        return anterior;
    }

    private LocalDateTime horario(CabecalhoSyslog.Momento momento) {
        return switch (momento) {
            case CabecalhoSyslog.Completo completo -> completo.horario();
            case CabecalhoSyslog.SemAno semAno -> {
                MonthDay dia = semAno.dia();
                int ano = anterior.getYear() + InferenciaAno.virada(anterior.getMonth(), dia.getMonth());
                yield dia.isValidYear(ano) ? LocalDate.of(ano, dia.getMonth(), dia.getDayOfMonth()).atTime(semAno.hora())
                        : anterior;
            }
        };
    }
}
