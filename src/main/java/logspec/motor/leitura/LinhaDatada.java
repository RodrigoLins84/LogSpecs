package logspec.motor.leitura;

import java.time.LocalDateTime;

/**
 * Linha do log contínuo, com o ano já decidido por {@link DatadorDeLinhas}.
 *
 * @param numero ordem de chegada
 * @param texto como veio da máquina, ainda sem limpeza
 * @param processada já faz parte de um evento entregue antes. Só faz o relógio andar
 */
public record LinhaDatada(long numero, LocalDateTime horario, String texto, boolean processada) {
}
