package logspec.motor.modelo;

import java.util.List;
import java.util.Map;

/** Segundo cabeçalho, no começo do corpo. {@code niveis} converte o nível escrito no log em severidade. */
public record CabecalhoInterno(
        String id,
        List<String> processos,
        List<Elemento> padrao,
        String campoNivel,
        Map<String, Severidade> niveis) {

    public CabecalhoInterno {
        processos = Listas.copiar(processos);
        padrao = Listas.copiar(padrao);
        niveis = niveis == null ? Map.of() : Map.copyOf(niveis);
    }
}
