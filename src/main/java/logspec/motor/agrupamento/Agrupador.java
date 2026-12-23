package logspec.motor.agrupamento;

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

/** Junta registros em eventos e os entrega classificados, na ordem da primeira linha. Serve para uma só análise. */
public final class Agrupador {

    private final ConjuntoRegrasCompilado regras;
    private final ClassificadorEventos classificador;
    private final Consumer<Evento> saida;
    private final Deque<EventoAberto> fila = new ArrayDeque<>();
    private final Map<Origem, EventoAberto> abertos = new HashMap<>();

    public Agrupador(ConjuntoRegrasCompilado regras, Consumer<Evento> saida) {
        this.regras = regras;
        this.classificador = new ClassificadorEventos(regras);
        this.saida = saida;
    }

    public void receber(Registro registro) {
        CorpoReconhecido corpo = regras.cabecalhos().reconhecer(registro.processo(), registro.corpo());
        Origem origem = Origem.de(registro);
        EventoAberto aberto = abertos.get(origem);
        if (aberto == null || !aberto.juntar(registro, corpo)) {
            abrir(origem, registro, corpo);
        }
    }

    /** Chamado uma vez, depois do último registro. */
    public void concluir() {
        abertos.clear();
        while (!fila.isEmpty()) {
            saida.accept(fila.poll().classificar(classificador));
        }
    }

    private void abrir(Origem origem, Registro registro, CorpoReconhecido corpo) {
        List<AgrupamentoCompilado> candidatos = regras.agrupamentos().stream()
                .filter(a -> a.valePara(registro.processo())).toList();
        EventoAberto novo = new EventoAberto(registro, corpo, candidatos);
        fila.add(novo);
        if (!candidatos.isEmpty()) {
            abertos.put(origem, novo);
        }
    }
}
