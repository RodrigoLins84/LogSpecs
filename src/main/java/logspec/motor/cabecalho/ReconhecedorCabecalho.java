package logspec.motor.cabecalho;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import logspec.motor.modelo.CabecalhoInterno;
import logspec.motor.modelo.Casar;
import logspec.motor.modelo.Severidade;
import logspec.motor.padrao.Casamento;
import logspec.motor.padrao.CompiladorPadrao;
import logspec.motor.padrao.PadraoCompilado;

/** Procura o cabeçalho interno no começo do corpo. O primeiro da lista que casar vence. */
public final class ReconhecedorCabecalho {

    private final Map<String, List<Compilado>> porProcesso = new HashMap<>();

    public ReconhecedorCabecalho(List<CabecalhoInterno> cabecalhos) {
        for (CabecalhoInterno cabecalho : cabecalhos) {
            Compilado compilado = new Compilado(cabecalho, CompiladorPadrao.compilar(cabecalho.padrao(), Casar.INICIO));
            for (String processo : cabecalho.processos()) {
                porProcesso.computeIfAbsent(processo, p -> new ArrayList<>()).add(compilado);
            }
        }
    }

    public CorpoReconhecido reconhecer(String processo, String corpo) {
        for (Compilado candidato : porProcesso.getOrDefault(processo, List.of())) {
            Optional<Casamento> casamento = candidato.padrao().casar(corpo);
            if (casamento.isPresent()) {
                return reconhecido(candidato.cabecalho(), casamento.get(), corpo);
            }
        }
        return new CorpoReconhecido(null, Map.of(), null, null, corpo);
    }

    private static CorpoReconhecido reconhecido(CabecalhoInterno cabecalho, Casamento casamento, String corpo) {
        String nivel = cabecalho.campoNivel() == null ? null : casamento.campos().get(cabecalho.campoNivel());
        Severidade severidade = nivel == null ? null : cabecalho.niveis().get(nivel);
        return new CorpoReconhecido(
                cabecalho.id(), casamento.campos(), nivel, severidade, corpo.substring(casamento.fim()));
    }

    private record Compilado(CabecalhoInterno cabecalho, PadraoCompilado padrao) {
    }
}
