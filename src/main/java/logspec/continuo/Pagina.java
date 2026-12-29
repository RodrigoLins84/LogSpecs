package logspec.continuo;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.regex.Pattern;
import logspec.erros.ErroApi;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * Linhas seguidas de um arquivo.
 *
 * @param marcadorAnterior o que o servidor devolveu por último; falta no primeiro envio
 * @param dataReferencia data da linha anterior à primeira desta página. Só é obrigatória no primeiro envio, em que é a
 *        da própria primeira linha. Depois, se vier, tem de ser a do marcador
 * @param arquivo de onde vieram as linhas
 * @param posicao byte seguinte à última linha desta página
 */
public record Pagina(
        Marcador marcadorAnterior,
        LocalDateTime dataReferencia,
        @Schema(required = true, pattern = "[0-9a-f]{64}") String arquivo,
        @Schema(required = true, minimum = "1") Long posicao,
        @Schema(required = true, minItems = 1, maxItems = MAXIMO_LINHAS) List<String> linhas) {

    static final int MAXIMO_LINHAS = 1000;
    static final int MAXIMO_LINHA = 1024 * 1024;

    private static final Pattern SHA256 = Pattern.compile("[0-9a-f]{64}");
    private static final int MAXIMO_BYTES_POR_CARACTERE = 3;
    private static final int ANO_MINIMO = 1970;
    private static final int ANO_MAXIMO = 9999;

    /** O que dá para conferir sem o banco. */
    void conferir() {
        if (marcadorAnterior != null) {
            conferirArquivo("marcadorAnterior.arquivo", marcadorAnterior.arquivo());
            conferirPosicao("marcadorAnterior.posicao", marcadorAnterior.posicao(), 0);
            if (marcadorAnterior.dataUltimaLinha() == null) {
                throw ErroApi.campoInvalido("marcadorAnterior.dataUltimaLinha", "Informe a data da última linha");
            }
        }
        if (dataReferencia != null
                && (dataReferencia.getYear() < ANO_MINIMO || dataReferencia.getYear() > ANO_MAXIMO)) {
            throw ErroApi.campoInvalido("dataReferencia", "O ano precisa estar entre 1970 e 9999");
        }
        conferirArquivo("arquivo", arquivo);
        conferirPosicao("posicao", posicao, 1);
        conferirLinhas();
    }

    private void conferirLinhas() {
        if (linhas == null || linhas.isEmpty()) {
            throw ErroApi.campoInvalido("linhas", "Envie pelo menos uma linha");
        }
        if (linhas.size() > MAXIMO_LINHAS) {
            throw ErroApi.campoInvalido("linhas", "O limite é de " + MAXIMO_LINHAS + " linhas por página");
        }
        for (int i = 0; i < linhas.size(); i++) {
            String linha = linhas.get(i);
            String campo = "linhas[" + i + "]";
            if (linha == null) {
                throw ErroApi.campoInvalido(campo, "A linha é nula. Uma linha em branco é um texto vazio");
            }
            if (linha.indexOf('\n') >= 0) {
                throw ErroApi.campoInvalido(campo, "Há uma quebra de linha no meio do texto");
            }
            if (linha.length() > MAXIMO_LINHA / MAXIMO_BYTES_POR_CARACTERE
                    && linha.getBytes(StandardCharsets.UTF_8).length > MAXIMO_LINHA) {
                throw ErroApi.grandeDemais("A linha " + (i + 1) + " da página passa de 1 MB");
            }
        }
    }

    private static void conferirArquivo(String campo, String valor) {
        if (valor == null || !SHA256.matcher(valor).matches()) {
            throw ErroApi.campoInvalido(campo, "Informe o SHA-256 da primeira linha do arquivo, em hexadecimal");
        }
    }

    private static void conferirPosicao(String campo, Long valor, long minimo) {
        if (valor == null || valor < minimo) {
            throw ErroApi.campoInvalido(campo, "Informe a posição no arquivo, a partir de " + minimo);
        }
    }
}
