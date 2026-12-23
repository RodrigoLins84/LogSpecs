package logspec.motor.leitura;

/**
 * Linha já limpa.
 *
 * @param arquivo posição do arquivo na lista de fontes, a partir de 0
 * @param numero número da linha no arquivo original, a partir de 1
 */
public record Linha(int arquivo, long numero, String texto) {
}
