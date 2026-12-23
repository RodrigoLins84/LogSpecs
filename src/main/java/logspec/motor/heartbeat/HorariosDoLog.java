package logspec.motor.heartbeat;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;

/**
 * Horários de todas as linhas do log, para saber o período e se um intervalo ficou vazio. Guarda só um número por
 * segundo diferente do anterior, então 1 milhão de linhas ocupa no máximo 8 MB.
 */
public final class HorariosDoLog {

    private long[] segundos = new long[1024];
    private int quantidade;
    private boolean ordenado = true;
    private LocalDateTime inicio;
    private LocalDateTime fim;

    public void receber(LocalDateTime horario) {
        if (inicio == null || horario.isBefore(inicio)) {
            inicio = horario;
        }
        if (fim == null || horario.isAfter(fim)) {
            fim = horario;
        }
        long segundo = segundo(horario);
        if (quantidade > 0 && segundos[quantidade - 1] == segundo) {
            return;
        }
        if (quantidade == segundos.length) {
            segundos = Arrays.copyOf(segundos, quantidade * 2);
        }
        ordenado &= quantidade == 0 || segundos[quantidade - 1] < segundo;
        segundos[quantidade++] = segundo;
    }

    public boolean vazio() {
        return quantidade == 0;
    }

    /** O menor horário lido, ou nulo se o log estiver vazio. */
    public LocalDateTime inicio() {
        return inicio;
    }

    /** O maior horário lido, ou nulo se o log estiver vazio. */
    public LocalDateTime fim() {
        return fim;
    }

    /** Linhas nos mesmos segundos de {@code de} e de {@code ate} não contam. */
    boolean semLinhasEntre(LocalDateTime de, LocalDateTime ate) {
        if (!ordenado) {
            Arrays.sort(segundos, 0, quantidade);
            ordenado = true;
        }
        int achado = Arrays.binarySearch(segundos, 0, quantidade, segundo(de) + 1);
        int seguinte = achado >= 0 ? achado : -achado - 1;
        return seguinte == quantidade || segundos[seguinte] >= segundo(ate);
    }

    private static long segundo(LocalDateTime horario) {
        return horario.toEpochSecond(ZoneOffset.UTC);
    }
}
