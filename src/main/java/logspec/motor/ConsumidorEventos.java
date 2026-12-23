package logspec.motor;

import logspec.motor.regra.Evento;

/** Recebe os eventos classificados, um por vez e na ordem da primeira linha. */
@FunctionalInterface
public interface ConsumidorEventos {

    void receber(Evento evento);
}
