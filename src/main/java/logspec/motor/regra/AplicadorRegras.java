package logspec.motor.regra;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import logspec.motor.cabecalho.CorpoReconhecido;
import logspec.motor.modelo.Regra;
import logspec.motor.padrao.Casamento;
import logspec.motor.padrao.CompiladorPadrao;
import logspec.motor.padrao.PadraoCompilado;

/** Procura a regra de uma mensagem: por prioridade e, na mesma prioridade, pela ordem da lista. A primeira vence. */
public final class AplicadorRegras {

    private final List<Compilada> compiladas;

    public AplicadorRegras(List<Regra> regras) {
        compiladas = regras.stream()
                .filter(Regra::ativa)
                .sorted(Comparator.comparing(Regra::prioridade))
                .map(regra -> new Compilada(regra, CompiladorPadrao.compilar(regra.padrao(), regra.casar())))
                .toList();
    }

    /** @param agrupamento id do agrupamento do evento, ou nulo se ele não for um grupo */
    public Optional<RegraAplicada> aplicar(String processo, CorpoReconhecido corpo, String agrupamento) {
        for (Compilada candidata : compiladas) {
            if (vale(candidata.regra().quando(), processo, corpo.cabecalho(), agrupamento)) {
                Optional<Casamento> casamento = candidata.padrao().casar(corpo.mensagem());
                if (casamento.isPresent()) {
                    return Optional.of(new RegraAplicada(candidata.regra(), casamento.get().campos()));
                }
            }
        }
        return Optional.empty();
    }

    /** Onde estão, na mensagem, as variáveis de uma regra que casou com ela. */
    public Map<String, PadraoCompilado.Posicao> posicoes(String regra, String mensagem) {
        return compiladas.stream().filter(c -> c.regra().id().equals(regra)).findFirst()
                .map(c -> c.padrao().posicoes(mensagem)).orElse(Map.of());
    }

    private static boolean vale(Regra.Condicoes quando, String processo, String cabecalho, String agrupamento) {
        return (quando.processos().isEmpty() || quando.processos().contains(processo))
                && (quando.cabecalhoInterno() == null || quando.cabecalhoInterno().equals(cabecalho))
                && (quando.agrupamento() == null || quando.agrupamento().equals(agrupamento));
    }

    private record Compilada(Regra regra, PadraoCompilado padrao) {
    }
}
