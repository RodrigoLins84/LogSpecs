package logspec.motor.padrao;

import java.util.Map;

/**
 * Resultado de um padrão que casou.
 *
 * @param campos variáveis capturadas, na ordem do padrão; as de trechos opcionais ausentes não aparecem
 * @param fim posição do primeiro caractere depois do trecho reconhecido
 */
public record Casamento(Map<String, String> campos, int fim) {
}
