package logspec.enviador;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Lê as linhas de um arquivo a partir de uma posição, sem carregá-lo na memória. Só {@code \n} separa linhas, como no
 * servidor.
 */
final class LeitorDeLinhas implements Closeable {

    private static final int BLOCO = 64 * 1024;
    /** De um {@code .gz} estragado, só se perde o que faltava entregar do bloco em que o erro apareceu. */
    private static final int BLOCO_COMPACTADO = 1024;

    private final InputStream conteudo;
    private final boolean compactado;
    private final boolean encerrado;
    private final byte[] bloco;
    private int noBloco;
    private int proximo;

    /** A linha que está sendo lida. O byte a mais diz se uma linha de tamanho máximo acabou ou continua. */
    private byte[] atual = new byte[BLOCO];
    private int tamanho;
    private long inicio;
    private boolean leuQuebra;
    private boolean acabou;
    private IOException estrago;

    /**
     * @param conteudo já descompactado e na posição {@code inicio}
     * @param compactado se um {@code .gz} estragado acaba no ponto em que o erro aparece
     * @param encerrado se nada mais será escrito no arquivo: uma última linha sem {@code \n} está completa
     */
    LeitorDeLinhas(InputStream conteudo, long inicio, boolean compactado, boolean encerrado) {
        this.conteudo = conteudo;
        this.inicio = inicio;
        this.compactado = compactado;
        this.encerrado = encerrado;
        this.bloco = new byte[compactado ? BLOCO_COMPACTADO : BLOCO];
    }

    /** @return nulo no fim. Uma última linha ainda pela metade fica para a próxima execução */
    Linha proxima() throws IOException {
        while (!leuQuebra && !acabou && tamanho <= Linha.MAXIMO_BYTES) {
            avancar();
        }
        if (leuQuebra || acabou) {
            if (tamanho == 0 && !leuQuebra || !leuQuebra && !encerrado && Linha.cabe(atual, 0, tamanho)) {
                return null;
            }
            if (Linha.cabe(atual, 0, tamanho)) {
                Linha linha = entregar(tamanho, leuQuebra ? 1 : 0, false);
                leuQuebra = false;
                return linha;
            }
        }
        return entregar(corte(), 0, true);
    }

    /** @return o erro que interrompeu a leitura de um {@code .gz}, ou nulo */
    IOException estrago() {
        return estrago;
    }

    @Override
    public void close() throws IOException {
        conteudo.close();
    }

    /** Copia para a linha atual o que houver no bloco, até a quebra ou até a linha não caber mais. */
    private void avancar() throws IOException {
        if (proximo == noBloco && !lerBloco()) {
            acabou = true;
            return;
        }
        int limite = Math.min(noBloco, proximo + Linha.MAXIMO_BYTES + 1 - tamanho);
        int i = proximo;
        while (i < limite && bloco[i] != '\n') {
            i++;
        }
        int copiar = i - proximo;
        if (tamanho + copiar > atual.length) {
            atual = Arrays.copyOf(atual, Math.min(Linha.MAXIMO_BYTES + 1, Math.max(atual.length * 2, tamanho + copiar)));
        }
        System.arraycopy(bloco, proximo, atual, tamanho, copiar);
        tamanho += copiar;
        proximo = i;
        if (i < limite) {
            leuQuebra = true;
            proximo++;
        }
    }

    private boolean lerBloco() throws IOException {
        try {
            proximo = 0;
            noBloco = 0;
            int lidos = conteudo.read(bloco);
            noBloco = Math.max(lidos, 0);
            return lidos > 0;
        } catch (IOException e) {
            if (!compactado || !ArquivoAberto.ehEstrago(e)) {
                throw e;
            }
            estrago = e;
            return false;
        }
    }

    /** Onde cortar uma linha que não cabe: o mais longe possível, sem partir um caractere. */
    private int corte() {
        int maximo = semPartirCaractere(Math.min(tamanho - 1, Linha.MAXIMO_BYTES));
        return Linha.cabe(atual, 0, maximo) ? maximo : semPartirCaractere(Linha.MAXIMO_BYTES / 3);
    }

    private int semPartirCaractere(int posicao) {
        int corte = posicao;
        while (corte > posicao - 3 && (atual[corte] & 0xC0) == 0x80) {
            corte--;
        }
        return (atual[corte] & 0xC0) == 0x80 ? posicao : corte;
    }

    private Linha entregar(int ate, int quebra, boolean cortada) {
        inicio += ate + quebra;
        Linha linha = new Linha(new String(atual, 0, ate, StandardCharsets.UTF_8), inicio, cortada);
        System.arraycopy(atual, ate, atual, 0, tamanho - ate);
        tamanho -= ate;
        return linha;
    }
}
