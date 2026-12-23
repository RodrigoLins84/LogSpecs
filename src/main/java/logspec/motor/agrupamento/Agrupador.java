package logspec.motor.agrupamento;

import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import logspec.motor.ConjuntoRegrasCompilado;
import logspec.motor.cabecalho.CorpoReconhecido;
import logspec.motor.leitura.Registro;
import logspec.motor.regra.ClassificadorEventos;
import logspec.motor.regra.Evento;

/**
 * Junta registros em eventos e os entrega classificados, na ordem da primeira linha. Serve para uma só análise.
 *
 * <p>Um evento espera na fila só enquanto ele, ou algum anterior a ele, ainda puder receber linhas.
 */
public final class Agrupador {

    private final ConjuntoRegrasCompilado regras;
    private final ClassificadorEventos classificador;
    private final Consumer<Evento> saida;
    private final Deque<EventoAberto> fila = new ArrayDeque<>();
    private final Map<Origem, EventoAberto> abertos = new HashMap<>();
    private final Map<String, LocalDateTime> ultimoHorario = new HashMap<>();

    public Agrupador(ConjuntoRegrasCompilado regras, Consumer<Evento> saida) {
        this.regras = regras;
        this.classificador = new ClassificadorEventos(regras);
        this.saida = saida;
    }

    public void receber(Registro registro) {
        fecharVencidos(registro);
        CorpoReconhecido corpo = regras.cabecalhos().reconhecer(registro.processo(), registro.corpo());
        Origem origem = Origem.de(registro);
        EventoAberto aberto = abertos.get(origem);
        if (aberto == null || !aberto.juntar(registro, corpo)) {
            aberto = abrir(registro, corpo);
        }
        if (aberto.aberto()) {
            abertos.put(origem, aberto);
        } else {
            abertos.remove(origem);
        }
        liberar();
    }

    /** Chamado uma vez, depois do último registro. */
    public void concluir() {
        abertos.values().forEach(e -> e.fechar(Fechamento.FIM_DO_LOG));
        abertos.clear();
        liberar();
    }

    /** Só há o que conferir quando o relógio do host muda. */
    private void fecharVencidos(Registro registro) {
        if (registro.horario().equals(ultimoHorario.put(registro.host(), registro.horario()))) {
            return;
        }
        abertos.values().removeIf(evento -> {
            evento.fecharSeVenceu(registro);
            return !evento.aberto();
        });
    }

    private void liberar() {
        while (!fila.isEmpty() && !fila.peek().aberto()) {
            saida.accept(fila.poll().classificar(classificador));
        }
    }

    private EventoAberto abrir(Registro registro, CorpoReconhecido corpo) {
        EventoAberto novo = new EventoAberto(registro, corpo, regras.agrupamentos().stream()
                .filter(a -> a.valePara(registro.processo())).toList());
        fila.add(novo);
        return novo;
    }
}
