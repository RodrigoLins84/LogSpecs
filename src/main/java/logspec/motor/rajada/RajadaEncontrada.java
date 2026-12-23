package logspec.motor.rajada;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * Eventos iguais repetidos em pouco tempo.
 *
 * @param rajada id da configuração de rajada
 * @param quantidade eventos na janela; {@code message repeated} conta como um
 */
public record RajadaEncontrada(
        String rajada,
        String host,
        String regra,
        Map<String, String> campos,
        long quantidade,
        LocalDateTime de,
        LocalDateTime ate) {
}
