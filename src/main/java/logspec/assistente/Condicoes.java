package logspec.assistente;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Predicate;
import logspec.analise.ConsultaEventos.EventoResumido;
import logspec.motor.modelo.Agrupamento;
import logspec.motor.modelo.CabecalhoInterno;
import logspec.motor.modelo.ConjuntoRegras;

/** O {@code quando} de uma regra sugerida. Sai das linhas, sem perguntar ao modelo. */
final class Condicoes {

    private Condicoes() {
    }

    /** O cabeçalho interno e o agrupamento só entram se forem os mesmos em todos e ainda existirem nas regras. */
    static ObjectNode dosEventos(List<EventoResumido> eventos, ConjuntoRegras conjunto) {
        ObjectNode quando = JsonNodeFactory.instance.objectNode();
        eventos.stream().map(EventoResumido::processo).distinct().sorted()
                .forEach(quando.putArray("processos")::add);
        String cabecalho = comum(eventos, EventoResumido::cabecalhoInterno,
                id -> conjunto.cabecalhosInternos().stream().map(CabecalhoInterno::id).anyMatch(id::equals));
        if (cabecalho != null) {
            quando.put("cabecalhoInterno", cabecalho);
        }
        String agrupamento = comum(eventos, EventoResumido::agrupamento,
                id -> conjunto.agrupamentos().stream().map(Agrupamento::id).anyMatch(id::equals));
        if (agrupamento != null) {
            quando.put("agrupamento", agrupamento);
        }
        return quando;
    }

    static ObjectNode doGrupo(String agrupamento) {
        return JsonNodeFactory.instance.objectNode().put("agrupamento", agrupamento);
    }

    private static String comum(List<EventoResumido> eventos, Function<EventoResumido, String> campo,
            Predicate<String> existe) {
        List<String> valores = eventos.stream().map(e -> Objects.requireNonNullElse(campo.apply(e), ""))
                .distinct().toList();
        return valores.size() == 1 && existe.test(valores.getFirst()) ? valores.getFirst() : null;
    }
}
