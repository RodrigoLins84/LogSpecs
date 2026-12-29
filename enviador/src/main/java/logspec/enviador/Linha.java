package logspec.enviador;

import java.nio.charset.StandardCharsets;

/** Uma linha do arquivo, sem o {@code \n}, ou um pedaço de uma linha grande demais para o servidor. */
final class Linha {

    /** O limite do servidor, em bytes UTF-8. */
    static final int MAXIMO_BYTES = 1024 * 1024;

    private static final int ASPAS_E_VIRGULA = 3;
    private static final int ESCAPE_CURTO = 2;
    private static final int ESCAPE_UNICODE = 6;
    private static final int BYTES_DE_UM_PAR = 4;

    private final String texto;
    private final long fim;
    private final boolean cortada;

    /**
     * @param fim byte seguinte à linha, já depois do {@code \n}
     * @param cortada se a linha do arquivo continua na próxima
     */
    Linha(String texto, long fim, boolean cortada) {
        this.texto = texto;
        this.fim = fim;
        this.cortada = cortada;
    }

    String texto() {
        return texto;
    }

    long fim() {
        return fim;
    }

    boolean cortada() {
        return cortada;
    }

    /** Um byte que não é UTF-8 vira {@code \uFFFD}, que ocupa 3. */
    static boolean cabe(byte[] bytes, int inicio, int tamanho) {
        return tamanho <= MAXIMO_BYTES && (tamanho <= MAXIMO_BYTES / 3
                || new String(bytes, inicio, tamanho, StandardCharsets.UTF_8)
                        .getBytes(StandardCharsets.UTF_8).length <= MAXIMO_BYTES);
    }

    /** Quanto a linha ocupa no JSON do pedido: um byte zerado, por exemplo, vira 6. */
    int tamanhoNoJson() {
        int tamanho = ASPAS_E_VIRGULA;
        for (int i = 0; i < texto.length(); i++) {
            char c = texto.charAt(i);
            if (c == '"' || c == '\\' || c == '\t' || c == '\r' || c == '\b' || c == '\f' || c == '\n') {
                tamanho += ESCAPE_CURTO;
            } else if (c < ' ') {
                tamanho += ESCAPE_UNICODE;
            } else if (c < 0x80) {
                tamanho++;
            } else if (c < 0x800) {
                tamanho += 2;
            } else if (Character.isHighSurrogate(c)) {
                tamanho += BYTES_DE_UM_PAR;
                i++;
            } else {
                tamanho += 3;
            }
        }
        return tamanho;
    }
}
