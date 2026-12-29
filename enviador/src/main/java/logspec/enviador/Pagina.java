package logspec.enviador;

import java.util.List;

/** Linhas seguidas de um arquivo, que cabem em um pedido. */
final class Pagina {

    static final int MAXIMO_LINHAS = 1000;
    static final int MAXIMO_JSON = 4 * 1024 * 1024;

    private final List<Linha> linhas;

    Pagina(List<Linha> linhas) {
        this.linhas = linhas;
    }

    List<Linha> linhas() {
        return linhas;
    }

    /** Byte seguinte à última linha. */
    long posicao() {
        return linhas.get(linhas.size() - 1).fim();
    }
}
