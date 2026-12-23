package logspec.motor.modelo;

import java.util.List;

final class Listas {

    private Listas() {
    }

    static <T> List<T> copiar(List<T> lista) {
        return lista == null ? List.of() : List.copyOf(lista);
    }
}
