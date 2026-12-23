package logspec.motor.regra;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import logspec.motor.ConjuntoRegrasCompilado;
import logspec.motor.cabecalho.CorpoReconhecido;
import logspec.motor.leitura.Registro;
import logspec.motor.modelo.Regra;
import logspec.motor.modelo.Severidade;

/** Transforma registros em eventos. Todo registro vira evento: o que não casa com regra sai como não reconhecido. */
public final class ClassificadorEventos {

    private final ConjuntoRegrasCompilado regras;

    public ClassificadorEventos(ConjuntoRegrasCompilado regras) {
        this.regras = regras;
    }

    /** Para um registro que não faz parte de um grupo. */
    public Evento classificar(Registro registro) {
        return classificar(registro, regras.cabecalhos().reconhecer(registro.processo(), registro.corpo()), List.of(), null, Map.of());
    }

    /**
     * A regra é testada na mensagem da primeira linha.
     *
     * @param juntados os outros registros do grupo
     * @param agrupamento id do agrupamento, ou nulo se não for um grupo
     * @param doGrupo variáveis capturadas nas continuações; se a regra tiver a mesma variável, vale a da regra
     */
    public Evento classificar(Registro registro, CorpoReconhecido corpo, List<Registro> juntados, String agrupamento,
            Map<String, String> doGrupo) {
        Optional<RegraAplicada> aplicada = regras.regras().aplicar(registro.processo(), corpo, agrupamento);
        if (aplicada.isEmpty()) {
            Severidade severidade = corpo.severidade() == null ? Severidade.INFO : corpo.severidade();
            return new Evento(registro, juntados, agrupamento, corpo.mensagem(), corpo.nivel(),
                    null, Evento.NAO_RECONHECIDO, severidade, doGrupo);
        }
        Map<String, String> campos = new LinkedHashMap<>(doGrupo);
        campos.putAll(aplicada.get().campos());
        Regra regra = aplicada.get().regra();
        return new Evento(registro, juntados, agrupamento, corpo.mensagem(), corpo.nivel(), regra.id(), regra.categoria(),
                aplicada.get().severidade(corpo.severidade()), campos);
    }
}
