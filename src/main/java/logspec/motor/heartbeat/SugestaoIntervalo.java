package logspec.motor.heartbeat;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** Intervalo e tolerância sugeridos para um heartbeat, a partir das ocorrências de uma regra. */
public record SugestaoIntervalo(double intervaloSegundos, double toleranciaSegundos) {

    private static final double TOLERANCIA_MINIMA = 2;

    /**
     * Usa a mediana, que não muda com algumas falhas no meio do log. Distâncias negativas (ajuste de relógio) ficam
     * de fora.
     *
     * @param series horários de cada série independente, na ordem do log
     * @return vazio se não houver duas ocorrências na mesma série ou se quase todas forem simultâneas
     */
    public static Optional<SugestaoIntervalo> sugerir(Collection<List<LocalDateTime>> series) {
        List<Double> distancias = new ArrayList<>();
        for (List<LocalDateTime> serie : series) {
            for (int i = 1; i < serie.size(); i++) {
                Duration distancia = Duration.between(serie.get(i - 1), serie.get(i));
                if (!distancia.isNegative()) {
                    distancias.add(distancia.toMillis() / 1000.0);
                }
            }
        }
        if (distancias.isEmpty()) {
            return Optional.empty();
        }
        distancias.sort(null);
        int meio = distancias.size() / 2;
        double mediana = distancias.size() % 2 == 1
                ? distancias.get(meio)
                : (distancias.get(meio - 1) + distancias.get(meio)) / 2;
        return mediana == 0
                ? Optional.empty()
                : Optional.of(new SugestaoIntervalo(mediana, Math.max(TOLERANCIA_MINIMA, mediana / 2)));
    }
}
