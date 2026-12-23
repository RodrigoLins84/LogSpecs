package logspec.motor.agrupamento;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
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
    private int linhas;
    private LocalDateTime ultimoHorario;
    /** Primeiro horário visto de cada outro host desde a última linha deste evento. */
    private final Map<String, LocalDateTime> outrosHosts = new HashMap<>();
    private boolean aberto;
    private Fechamento fechamento;

    /** @param agrupamentos os que valem para o processo do registro */
    EventoAberto(Registro registro, CorpoReconhecido corpo, List<AgrupamentoCompilado> agrupamentos) {
        this.registro = registro;
        this.corpo = corpo;
        contar(registro);
        Optional<AgrupamentoCompilado> iniciado = agrupamentos.stream()
                .filter(a -> a.modo() == Modo.INICIO_FIM && a.inicia(corpo.mensagem())).findFirst();
        if (iniciado.isPresent()) {
            grupo = iniciado.get();
            aberto = true;
            fecharSeAcabou(corpo);
        } else {
            candidatos = agrupamentos.stream().filter(a -> a.modo() == Modo.CONTINUACAO).toList();
            aberto = !candidatos.isEmpty();
        }
    }

    boolean aberto() {
        return aberto;
    }

    /** @return falso se a linha não pertence a este evento, que então fica fechado */
    boolean juntar(Registro novo, CorpoReconhecido corpoNovo) {
        boolean junta = inicioFim() ? !grupo.separa(ultimoHorario, novo.horario()) : continua(novo, corpoNovo);
        if (!junta) {
            fechar(Fechamento.INTERVALO);
            return false;
        }
        juntados.add(novo);
        contar(novo);
        fecharSeAcabou(corpoNovo);
        return true;
    }

    /**
     * Fecha o evento se, pela linha dada, de qualquer origem, já passou o intervalo máximo. Cada host é medido pelo
     * próprio relógio, para que a diferença entre os relógios de dois hosts não parta um grupo.
     */
    void fecharSeVenceu(Registro linha) {
        LocalDateTime desde = linha.host().equals(registro.host())
                ? ultimoHorario
                : outrosHosts.computeIfAbsent(linha.host(), host -> linha.horario());
        boolean venceu = inicioFim()
                ? grupo.separa(desde, linha.horario())
                : candidatos.stream().allMatch(c -> c.separa(desde, linha.horario()));
        if (venceu) {
            fechar(Fechamento.INTERVALO);
        }
    }

    /** Se a linha for uma continuação, define o grupo e guarda os campos dela. */
    private boolean continua(Registro novo, CorpoReconhecido corpoNovo) {
        if (corpoNovo.cabecalho() != null) {
            return false;
        }
        for (AgrupamentoCompilado candidato : candidatos) {
            if (candidato.cheio(linhas) || candidato.separa(ultimoHorario, novo.horario())) {
                continue;
            }
            Optional<Casamento> casamento = candidato.continuacao(novo.corpo());
            if (casamento.isPresent()) {
                grupo = candidato;
                candidatos = List.of(candidato);
                campos.putAll(casamento.get().campos());
                return true;
            }
        }
        return false;
    }

    /** As linhas sem cabeçalho do syslog também contam. Um registro nunca é dividido, então o limite pode ser passado. */
    private void contar(Registro novo) {
        linhas += 1 + novo.continuacoes().size();
        ultimoHorario = novo.horario();
        outrosHosts.clear();
    }

    private void fecharSeAcabou(CorpoReconhecido ultimo) {
        if (inicioFim() && grupo.termina(ultimo.mensagem())) {
            fechar(Fechamento.FIM);
        } else if (grupo.cheio(linhas)) {
            fechar(Fechamento.LIMITE);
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
