package logspec.motor.agrupamento;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import logspec.motor.cabecalho.CorpoReconhecido;
import logspec.motor.leitura.Registro;
import logspec.motor.modelo.Agrupamento.Modo;
import logspec.motor.padrao.Casamento;
import logspec.motor.regra.ClassificadorEventos;
import logspec.motor.regra.Evento;

/** Evento em montagem, que pode ou não receber mais linhas. */
final class EventoAberto {

    private final Registro registro;
    private final CorpoReconhecido corpo;
    /** Agrupamentos de continuação que podem aceitar a próxima linha. Depois da primeira junção, só o que a aceitou. */
    private List<AgrupamentoCompilado> candidatos = List.of();
    private final List<Registro> juntados = new ArrayList<>();
    private final Map<String, String> campos = new LinkedHashMap<>();
    /** Nulo enquanto o evento tiver um registro só e não tiver sido aberto por um {@code inicio}. */
    private AgrupamentoCompilado grupo;
    private boolean aberto;
    private Fechamento fechamento;

    /** @param agrupamentos os que valem para o processo do registro */
    EventoAberto(Registro registro, CorpoReconhecido corpo, List<AgrupamentoCompilado> agrupamentos) {
        this.registro = registro;
        this.corpo = corpo;
        Optional<AgrupamentoCompilado> iniciado = agrupamentos.stream()
                .filter(a -> a.modo() == Modo.INICIO_FIM && a.inicia(corpo.mensagem())).findFirst();
        if (iniciado.isPresent()) {
            grupo = iniciado.get();
            aberto = true;
            fecharSeForFim(corpo);
        } else {
            candidatos = agrupamentos.stream().filter(a -> a.modo() == Modo.CONTINUACAO).toList();
            aberto = !candidatos.isEmpty();
        }
    }

    boolean aberto() {
        return aberto;
    }

    /** @return falso se a linha não pertence a este evento */
    boolean juntar(Registro novo, CorpoReconhecido corpoNovo) {
        return inicioFim() ? juntarAteOFim(novo, corpoNovo) : juntarContinuacao(novo, corpoNovo);
    }

    private boolean juntarAteOFim(Registro novo, CorpoReconhecido corpoNovo) {
        juntados.add(novo);
        fecharSeForFim(corpoNovo);
        return true;
    }

    private boolean juntarContinuacao(Registro novo, CorpoReconhecido corpoNovo) {
        if (corpoNovo.cabecalho() != null) {
            return false;
        }
        for (AgrupamentoCompilado candidato : candidatos) {
            Optional<Casamento> casamento = candidato.continuacao(novo.corpo());
            if (casamento.isPresent()) {
                grupo = candidato;
                candidatos = List.of(candidato);
                juntados.add(novo);
                campos.putAll(casamento.get().campos());
                return true;
            }
        }
        return false;
    }

    private void fecharSeForFim(CorpoReconhecido ultimo) {
        if (grupo.termina(ultimo.mensagem())) {
            fechar(Fechamento.FIM);
        }
    }

    /** O motivo só é registrado em grupos {@code inicio_fim}. */
    void fechar(Fechamento motivo) {
        if (aberto) {
            aberto = false;
            fechamento = inicioFim() ? motivo : null;
        }
    }

    private boolean inicioFim() {
        return grupo != null && grupo.modo() == Modo.INICIO_FIM;
    }

    Evento classificar(ClassificadorEventos classificador) {
        return classificador.classificar(
                registro, corpo, juntados, grupo == null ? null : grupo.id(), campos, fechamento);
    }
}
