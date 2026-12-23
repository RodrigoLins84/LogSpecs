package logspec.motor.leitura;

/**
 * @param linhas linhas lidas, sem contar as em branco
 * @param linhasSemCabecalho linhas que não tinham cabeçalho nem registro anterior ao qual se juntar
 */
public record ResumoLeitura(long linhas, long linhasSemCabecalho) {
}
