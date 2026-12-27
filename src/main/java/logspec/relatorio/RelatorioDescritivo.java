package logspec.relatorio;

import java.time.Instant;

/**
 * Relatório escrito pelo modelo.
 *
 * @param texto pode ter erros e é só texto, mesmo que pareça HTML
 * @param cortado o modelo parou antes de terminar
 */
public record RelatorioDescritivo(String texto, String modelo, boolean cortado, Instant geradoEm) {
}
