package logspec.motor.modelo;

import java.util.List;

/** Junta várias linhas em um evento. */
public record Agrupamento(
        String id,
        List<String> processos,
        Modo modo,
        List<Trecho> continuacao,
        List<Trecho> inicio,
        List<Trecho> fim,
        int maxLinhas,
        int intervaloMaxSegundos) {

    public enum Modo {
        CONTINUACAO,
        INICIO_FIM
    }

    public Agrupamento {
        processos = Listas.copiar(processos);
        continuacao = Listas.copiar(continuacao);
        inicio = Listas.copiar(inicio);
        fim = Listas.copiar(fim);
    }
}
