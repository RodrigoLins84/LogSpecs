package logspec.enviador;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Junta as linhas em páginas de até 1.000 linhas ou 4 MB de JSON. */
final class Paginador {

    private final LeitorDeLinhas leitor;
    private Linha sobra;

    Paginador(LeitorDeLinhas leitor) {
        this.leitor = leitor;
    }

    /** @return nulo no fim */
    Pagina proxima() throws IOException {
        List<Linha> linhas = new ArrayList<>();
        int tamanho = 0;
        Linha linha = sobra != null ? sobra : leitor.proxima();
        sobra = null;
        while (linha != null) {
            tamanho += linha.tamanhoNoJson();
            // Uma linha sozinha sempre vai: com 1 MB, ocupa no máximo 6 MB, e o servidor aceita 8.
            if (tamanho > Pagina.MAXIMO_JSON && !linhas.isEmpty()) {
                sobra = linha;
                break;
            }
            linhas.add(linha);
            if (linhas.size() == Pagina.MAXIMO_LINHAS) {
                break;
            }
            linha = leitor.proxima();
        }
        return linhas.isEmpty() ? null : new Pagina(linhas);
    }
}
