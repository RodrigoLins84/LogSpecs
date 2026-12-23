package logspec.motor.leitura;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Linha com cabeçalho do syslog, mais as linhas sem cabeçalho que vieram logo depois.
 *
 * @param arquivo posição do arquivo na lista de fontes, a partir de 0
 * @param linha número da linha no arquivo original
 * @param pid nulo quando ausente
 * @param corpo tudo depois do cabeçalho do syslog; em {@code message repeated}, o conteúdo dos colchetes
 * @param repeticoes 1, ou o N de {@code message repeated N times}
 */
public record Registro(
        int arquivo,
        long linha,
        LocalDateTime horario,
        String host,
        String processo,
        String pid,
        String corpo,
        int repeticoes,
        List<Linha> continuacoes) {

    public Registro {
        continuacoes = List.copyOf(continuacoes);
    }
}
