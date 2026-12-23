package logspec.motor.agrupamento;

import logspec.motor.leitura.Registro;

/**
 * Quem escreveu a linha. Só linhas da mesma origem se juntam em um evento.
 *
 * @param pid nulo quando ausente, como no kernel; sem PID é uma origem diferente de com PID
 */
public record Origem(String host, String processo, String pid) {

    public static Origem de(Registro registro) {
        return new Origem(registro.host(), registro.processo(), registro.pid());
    }
}
