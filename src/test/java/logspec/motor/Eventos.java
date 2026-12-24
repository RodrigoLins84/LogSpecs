package logspec.motor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import logspec.motor.leitura.Registro;
import logspec.motor.modelo.Severidade;
import logspec.motor.regra.Evento;

/** Eventos prontos para testar as etapas que vêm depois das regras. */
public final class Eventos {

    public static final LocalDateTime ZERO = LocalDateTime.parse("2026-09-07T10:00:00");

    private Eventos() {
    }

    public static LocalDateTime em(long segundos) {
        return ZERO.plusSeconds(segundos);
    }

    /** @param regra nula para um evento não reconhecido */
    public static Evento evento(long segundos, String host, String regra, Severidade severidade,
            Map<String, String> campos) {
        Registro registro = new Registro(0, 1, em(segundos), host, "proc", null, "m", 1, List.of());
        return new Evento(registro, List.of(), null, null, "m", null, regra,
                regra == null ? Evento.NAO_RECONHECIDO : "TESTE", severidade, campos, null);
    }
}
