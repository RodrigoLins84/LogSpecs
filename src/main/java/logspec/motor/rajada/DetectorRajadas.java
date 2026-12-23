package logspec.motor.rajada;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import logspec.motor.modelo.Rajada;
import logspec.motor.regra.Evento;

/** Procura eventos iguais repetidos em uma janela de tempo. Serve para uma só análise. */
public final class DetectorRajadas {

    /** A cada quantos eventos as janelas vencidas são descartadas, para a memória não crescer com o log. */
    private static final int EVENTOS_ENTRE_LIMPEZAS = 10_000;

    private final List<Procura> procuras;
    private final Map<String, LocalDateTime> ultimoHorario = new HashMap<>();
    private long eventos;

    public DetectorRajadas(List<Rajada> rajadas) {
        procuras = rajadas.stream().map(Procura::new).toList();
    }

    /** Os eventos chegam na ordem do log. */
    public void receber(Evento evento) {
        ultimoHorario.put(evento.registro().host(), evento.registro().horario());
        if (evento.reconhecido()) {
            procuras.forEach(p -> p.receber(evento));
        }
        if (++eventos % EVENTOS_ENTRE_LIMPEZAS == 0) {
            procuras.forEach(p -> p.descartarVencidas(ultimoHorario));
        }
    }

    /** Rajadas na ordem das regras e, em cada uma, por horário. */
    public List<RajadaEncontrada> concluir() {
        return procuras.stream().flatMap(p -> p.concluir().stream()).toList();
    }

    private record Chave(String host, String regra, Map<String, String> campos) {
    }

    /** Janela que começa na primeira ocorrência. Só guarda os horários até ela virar uma rajada. */
    private static final class Janela {

        private final Deque<LocalDateTime> horarios = new ArrayDeque<>();
        private LocalDateTime de;
        private LocalDateTime ate;
        private long quantidade;

        boolean rajada() {
            return quantidade > 0;
        }

        LocalDateTime inicio() {
            return rajada() ? de : horarios.peek();
        }
    }

    private static final class Procura {

        private final Rajada rajada;
        private final Duration tamanho;
        private final Map<Chave, Janela> janelas = new LinkedHashMap<>();
        private final List<RajadaEncontrada> encontradas = new ArrayList<>();

        Procura(Rajada rajada) {
            this.rajada = rajada;
            this.tamanho = Duration.ofSeconds(rajada.janelaSegundos());
        }

        void receber(Evento evento) {
            if (evento.severidade().compareTo(rajada.severidadeMinima()) < 0) {
                return;
            }
            Chave chave = new Chave(evento.registro().host(), evento.regra(), evento.campos());
            LocalDateTime horario = evento.registro().horario();
            Janela janela = janelas.computeIfAbsent(chave, c -> new Janela());
            if (janela.rajada() && !cabe(janela.de, horario)) {
                registrar(chave, janela);
                janela = new Janela();
                janelas.put(chave, janela);
            }
            if (janela.rajada()) {
                janela.quantidade++;
                janela.ate = horario.isAfter(janela.ate) ? horario : janela.ate;
                return;
            }
            while (!janela.horarios.isEmpty() && !cabe(janela.horarios.peek(), horario)) {
                janela.horarios.remove();
            }
            janela.horarios.add(horario);
            if (janela.horarios.size() >= rajada.minimo()) {
                janela.de = janela.horarios.peek();
                janela.ate = janela.horarios.stream().max(Comparator.naturalOrder()).orElseThrow();
                janela.quantidade = janela.horarios.size();
                janela.horarios.clear();
            }
        }

        /** Um horário anterior ao início (ajuste de relógio) não cabe. */
        private boolean cabe(LocalDateTime inicio, LocalDateTime horario) {
            Duration distancia = Duration.between(inicio, horario);
            return !distancia.isNegative() && distancia.compareTo(tamanho) <= 0;
        }

        void descartarVencidas(Map<String, LocalDateTime> agora) {
            janelas.entrySet().removeIf(e -> {
                boolean venceu = !cabe(e.getValue().inicio(), agora.get(e.getKey().host()));
                if (venceu && e.getValue().rajada()) {
                    registrar(e.getKey(), e.getValue());
                }
                return venceu;
            });
        }

        private void registrar(Chave chave, Janela janela) {
            encontradas.add(new RajadaEncontrada(rajada.id(), chave.host(), chave.regra(), chave.campos(),
                    janela.quantidade, janela.de, janela.ate));
        }

        List<RajadaEncontrada> concluir() {
            janelas.forEach((chave, janela) -> {
                if (janela.rajada()) {
                    registrar(chave, janela);
                }
            });
            janelas.clear();
            encontradas.sort(Comparator.comparing(RajadaEncontrada::de));
            return encontradas;
        }
    }
}
