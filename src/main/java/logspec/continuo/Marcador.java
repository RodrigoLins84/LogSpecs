package logspec.continuo;

import java.time.LocalDateTime;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * Até onde o envio de um log chegou.
 *
 * @param arquivo SHA-256 da primeira linha do arquivo, que o identifica mesmo depois de renomeado
 * @param posicao byte seguinte à última linha enviada, no conteúdo descompactado
 * @param dataUltimaLinha horário local da máquina, com o ano
 */
public record Marcador(
        @Schema(required = true, pattern = "[0-9a-f]{64}") String arquivo,
        @Schema(required = true, minimum = "0") Long posicao,
        @Schema(required = true) LocalDateTime dataUltimaLinha) {
}
