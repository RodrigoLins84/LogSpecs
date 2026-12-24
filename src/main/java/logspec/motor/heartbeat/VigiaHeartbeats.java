package logspec.motor.heartbeat;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import logspec.motor.heartbeat.FalhaHeartbeat.Tipo;
import logspec.motor.modelo.Heartbeat;
import logspec.motor.regra.Evento;

/** Procura buracos nas mensagens periódicas, sempre pelo horário do log. Serve para uma só análise. */
public final class VigiaHeartbeats {

    private static final String HOST = "host";

    private final List<Vigiado> vigiados;

    public VigiaHeartbeats(List<Heartbeat> heartbeats) {
        vigiados = heartbeats.stream().map(Vigiado::new).toList();
    }

    /** Os eventos chegam na ordem do log. */
    public void receber(Evento evento) {
        if (!evento.reconhecido()) {
            return;
        }
        for (Vigiado vigiado : vigiados) {
            if (vigiado.heartbeat.regra().equals(evento.regra())) {
                vigiado.receber(evento);
            }
        }
    }

    /** Falhas na ordem dos heartbeats nas regras e, em cada um, por chave e horário. */
    public List<FalhaHeartbeat> concluir(HorariosDoLog log) {
        if (log.vazio()) {
            return List.of();
        }
        return vigiados.stream().flatMap(v -> v.falhas(log).stream()).toList();
    }

    /**
     * Identifica uma série. Campos ausentes do evento ficam de fora.
     *
     * <p>O nome do campo não pode ter ponto, então {@code campo.host} não se confunde com outra variável.
     */
    public static Map<String, String> chave(List<String> campos, String host, Map<String, String> valores) {
        Map<String, String> chave = new LinkedHashMap<>();
        chave.put(HOST, host);
        for (String campo : campos) {
            String valor = valores.get(campo);
            if (valor != null) {
                chave.put(campo.equals(HOST) ? "campo." + HOST : campo, valor);
            }
        }
        return chave;
    }

    private record Buraco(LocalDateTime de, LocalDateTime ate) {
    }

    private static final class Serie {
        private LocalDateTime menor;
        private LocalDateTime maior;
        private LocalDateTime ultima;
        private final List<Buraco> interrupcoes = new ArrayList<>();
    }

    private static final class Vigiado {

        private final Heartbeat heartbeat;
        private final Duration limite;
        private final Map<Map<String, String>, Serie> series = new HashMap<>();

        Vigiado(Heartbeat heartbeat) {
            this.heartbeat = heartbeat;
            this.limite = Duration.ofMillis(
                    Math.round((heartbeat.intervaloSegundos() + heartbeat.toleranciaSegundos()) * 1000));
        }

        void receber(Evento evento) {
            LocalDateTime horario = evento.registro().horario();
            Serie serie = series.computeIfAbsent(
                    chave(heartbeat.chave(), evento.registro().host(), evento.campos()), c -> new Serie());
            if (serie.ultima == null) {
                serie.menor = horario;
                serie.maior = horario;
            } else {
                if (passa(serie.ultima, horario)) {
                    serie.interrupcoes.add(new Buraco(serie.ultima, horario));
                }
                serie.menor = horario.isBefore(serie.menor) ? horario : serie.menor;
                serie.maior = horario.isAfter(serie.maior) ? horario : serie.maior;
            }
            serie.ultima = horario;
        }

        /** Se o relógio andou para trás, a distância é negativa e não passa do limite. */
        private boolean passa(LocalDateTime de, LocalDateTime ate) {
            return Duration.between(de, ate).compareTo(limite) > 0;
        }

        List<FalhaHeartbeat> falhas(HorariosDoLog log) {
            List<FalhaHeartbeat> falhas = new ArrayList<>();
            if (series.isEmpty()) {
                acrescentar(falhas, Tipo.NUNCA_OCORREU, Map.of(), log.inicio(), log.fim(), log);
                return falhas;
            }
            series.entrySet().stream()
                    .sorted(Comparator.comparing(e -> String.join("\0", e.getKey().values())))
                    .forEach(e -> {
                        Serie serie = e.getValue();
                        List<FalhaHeartbeat> daSerie = new ArrayList<>();
                        acrescentar(daSerie, Tipo.ATRASO_NO_INICIO, e.getKey(), log.inicio(), serie.menor, log);
                        serie.interrupcoes.forEach(
                                b -> acrescentar(daSerie, Tipo.INTERRUPCAO, e.getKey(), b.de(), b.ate(), log));
                        acrescentar(daSerie, Tipo.NAO_VOLTOU, e.getKey(), serie.maior, log.fim(), log);
                        daSerie.sort(Comparator.comparing(FalhaHeartbeat::de));
                        falhas.addAll(daSerie);
                    });
            return falhas;
        }

        private void acrescentar(List<FalhaHeartbeat> falhas, Tipo tipo, Map<String, String> chave,
                LocalDateTime de, LocalDateTime ate, HorariosDoLog log) {
            if (!passa(de, ate)) {
                return;
            }
            long segundos = Math.round(Duration.between(de, ate).toMillis() / 1000.0);
            long perdidas = Math.max(1, Math.round(segundos / heartbeat.intervaloSegundos()) - 1);
            falhas.add(new FalhaHeartbeat(
                    heartbeat.id(), tipo, chave, de, ate, segundos, perdidas, log.semLinhasEntre(de, ate)));
        }
    }
}
