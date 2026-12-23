package logspec.motor.modelo;

/** Muitos eventos iguais em pouco tempo. */
public record Rajada(String id, Severidade severidadeMinima, int janelaSegundos, int minimo) {
}
