package logspec.motor.heartbeat;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Período em que uma mensagem periódica deixou de aparecer.
 *
 * @param heartbeat id do heartbeat
 * @param chave host e campos que identificam a série; vazia em {@code nunca_ocorreu}, em que não há série
 * @param logSemLinhas verdadeiro se o log inteiro ficou sem linhas no período: parou o equipamento ou o log, e não só
 *     a tarefa
 */
public record FalhaHeartbeat(
        String heartbeat,
        Tipo tipo,
        Map<String, String> chave,
        LocalDateTime de,
        LocalDateTime ate,
        long segundos,
        long ocorrenciasPerdidas,
        boolean logSemLinhas) {

    public enum Tipo {
        INTERRUPCAO,
        ATRASO_NO_INICIO,
        NAO_VOLTOU,
        NUNCA_OCORREU
    }

    public FalhaHeartbeat {
        chave = Collections.unmodifiableMap(new LinkedHashMap<>(chave));
    }
}
