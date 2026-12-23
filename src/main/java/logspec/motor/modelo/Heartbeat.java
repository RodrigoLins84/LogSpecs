package logspec.motor.modelo;

import java.util.List;

/** Vigia a repetição dos eventos de uma regra. {@code chave} separa séries independentes. */
public record Heartbeat(
        String id,
        String nome,
        String regra,
        List<String> chave,
        double intervaloSegundos,
        double toleranciaSegundos,
        Severidade severidade) {

    public Heartbeat {
        chave = Listas.copiar(chave);
    }
}
