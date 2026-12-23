package logspec.motor.agrupamento;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import logspec.motor.cabecalho.CorpoReconhecido;
import logspec.motor.leitura.Registro;
import logspec.motor.padrao.Casamento;
import logspec.motor.regra.ClassificadorEventos;
import logspec.motor.regra.Evento;

/** Evento que ainda pode receber linhas. */
final class EventoAberto {

    private final Registro registro;
    private final CorpoReconhecido corpo;
    /** Agrupamentos que ainda podem receber a próxima linha. Depois da primeira junção, só o que a aceitou. */
    private List<AgrupamentoCompilado> candidatos;
    private final List<Registro> juntados = new ArrayList<>();
    private final Map<String, String> campos = new LinkedHashMap<>();
    private AgrupamentoCompilado grupo;

    EventoAberto(Registro registro, CorpoReconhecido corpo, List<AgrupamentoCompilado> candidatos) {
        this.registro = registro;
        this.corpo = corpo;
        this.candidatos = candidatos;
    }

    /** @return falso se a linha não pertence a este evento */
    boolean juntar(Registro novo, CorpoReconhecido corpoNovo) {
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

    Evento classificar(ClassificadorEventos classificador) {
        return classificador.classificar(registro, corpo, juntados, grupo == null ? null : grupo.id(), campos);
    }
}
