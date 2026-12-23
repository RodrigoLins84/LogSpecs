package logspec.motor.modelo;

import java.util.List;

/** Padrão usado por um agrupamento. Sem {@code casar}, vale {@link Casar#TUDO}. */
public record Trecho(Casar casar, List<Elemento> padrao) {

    public Trecho {
        casar = casar == null ? Casar.TUDO : casar;
        padrao = Listas.copiar(padrao);
    }
}
