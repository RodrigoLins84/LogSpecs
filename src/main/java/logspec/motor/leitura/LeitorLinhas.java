package logspec.motor.leitura;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Consumer;
import java.util.zip.GZIPInputStream;

/** Lê vários arquivos como uma sequência única, sem carregar nenhum inteiro na memória. */
public final class LeitorLinhas {

    private static final int TAMANHO_BLOCO = 64 * 1024;
    private static final char BOM = '\uFEFF';

    private LeitorLinhas() {
    }

    /** Entrega as linhas limpas, na ordem das fontes. Linhas em branco são ignoradas, mas contam na numeração. */
    public static void ler(List<FonteLinhas> fontes, Consumer<Linha> saida) throws IOException {
        for (int arquivo = 0; arquivo < fontes.size(); arquivo++) {
            try (InputStream bytes = fontes.get(arquivo).abrir();
                    Reader leitor = new InputStreamReader(descompactar(bytes), StandardCharsets.UTF_8)) {
                lerArquivo(arquivo, leitor, saida);
            }
        }
    }

    /** Só {@code \n} separa linhas, como no {@code grep -n}: um {@code \r} solto não pode mudar a numeração. */
    private static void lerArquivo(int arquivo, Reader leitor, Consumer<Linha> saida) throws IOException {
        char[] bloco = new char[TAMANHO_BLOCO];
        StringBuilder atual = new StringBuilder();
        long numero = 1;
        int lidos;
        while ((lidos = leitor.read(bloco)) != -1) {
            int inicio = 0;
            for (int i = 0; i < lidos; i++) {
                if (bloco[i] == '\n') {
                    atual.append(bloco, inicio, i - inicio);
                    entregar(arquivo, numero++, atual, saida);
                    inicio = i + 1;
                }
            }
            atual.append(bloco, inicio, lidos - inicio);
        }
        entregar(arquivo, numero, atual, saida);
    }

    private static void entregar(int arquivo, long numero, StringBuilder conteudo, Consumer<Linha> saida) {
        int inicio = numero == 1 && !conteudo.isEmpty() && conteudo.charAt(0) == BOM ? 1 : 0;
        int fim = conteudo.length();
        if (fim > inicio && conteudo.charAt(fim - 1) == '\r') {
            fim--;
        }
        String texto = Limpeza.limpar(conteudo.substring(inicio, fim));
        conteudo.setLength(0);
        if (!texto.isBlank()) {
            saida.accept(new Linha(arquivo, numero, texto));
        }
    }

    /** Reconhece o gzip pelos dois primeiros bytes, porque o nome do arquivo pode enganar. */
    private static InputStream descompactar(InputStream bytes) throws IOException {
        BufferedInputStream entrada = new BufferedInputStream(bytes, TAMANHO_BLOCO);
        entrada.mark(2);
        boolean gzip = entrada.read() == 0x1F && entrada.read() == 0x8B;
        entrada.reset();
        return gzip ? new GZIPInputStream(entrada, TAMANHO_BLOCO) : entrada;
    }
}
