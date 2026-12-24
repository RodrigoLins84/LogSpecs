package logspec.motor.leitura;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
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
                int posicao = arquivo;
                percorrer(leitor, (numero, conteudo) -> {
                    String texto = Limpeza.limpar(conteudo);
                    if (!texto.isBlank()) {
                        saida.accept(new Linha(posicao, numero, texto));
                    }
                    return true;
                });
            }
        }
    }

    /**
     * Linhas como estão no arquivo, com cores e códigos do rsyslog. Para de ler depois da última pedida.
     *
     * @return por número; as que não existem ficam de fora
     */
    public static SortedMap<Long, String> originais(FonteLinhas fonte, Collection<Long> numeros) throws IOException {
        SortedMap<Long, String> linhas = new TreeMap<>();
        if (numeros.isEmpty()) {
            return linhas;
        }
        Set<Long> pedidas = new HashSet<>(numeros);
        long ultima = Collections.max(pedidas);
        try (InputStream bytes = fonte.abrir();
                Reader leitor = new InputStreamReader(descompactar(bytes), StandardCharsets.UTF_8)) {
            percorrer(leitor, (numero, conteudo) -> {
                if (pedidas.contains(numero)) {
                    linhas.put(numero, conteudo);
                }
                return numero < ultima;
            });
        }
        return linhas;
    }

    @FunctionalInterface
    private interface Recebedor {
        /** @return falso para parar de ler */
        boolean receber(long numero, String conteudo);
    }

    /** Só {@code \n} separa linhas, como no {@code grep -n}: um {@code \r} solto não pode mudar a numeração. */
    private static void percorrer(Reader leitor, Recebedor saida) throws IOException {
        char[] bloco = new char[TAMANHO_BLOCO];
        StringBuilder atual = new StringBuilder();
        long numero = 1;
        int lidos;
        while ((lidos = leitor.read(bloco)) != -1) {
            int inicio = 0;
            for (int i = 0; i < lidos; i++) {
                if (bloco[i] == '\n') {
                    atual.append(bloco, inicio, i - inicio);
                    if (!entregar(numero++, atual, saida)) {
                        return;
                    }
                    inicio = i + 1;
                }
            }
            atual.append(bloco, inicio, lidos - inicio);
        }
        entregar(numero, atual, saida);
    }

    private static boolean entregar(long numero, StringBuilder conteudo, Recebedor saida) {
        int inicio = numero == 1 && !conteudo.isEmpty() && conteudo.charAt(0) == BOM ? 1 : 0;
        int fim = conteudo.length();
        if (fim > inicio && conteudo.charAt(fim - 1) == '\r') {
            fim--;
        }
        String texto = conteudo.substring(inicio, fim);
        conteudo.setLength(0);
        return saida.receber(numero, texto);
    }

    /** Reconhece o gzip pelos dois primeiros bytes, porque o nome do arquivo pode enganar. */
    public static InputStream descompactar(InputStream bytes) throws IOException {
        BufferedInputStream entrada = new BufferedInputStream(bytes, TAMANHO_BLOCO);
        entrada.mark(2);
        boolean gzip = entrada.read() == 0x1F && entrada.read() == 0x8B;
        entrada.reset();
        return gzip ? new GZIPInputStream(entrada, TAMANHO_BLOCO) : entrada;
    }
}
