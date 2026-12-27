package logspec.assistente;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import logspec.analise.ConsultaEventos.TextoDoEvento;

/**
 * As linhas do log que vão para o modelo, dentro de um bloco de dados. O log não consegue fechar o bloco: as marcas
 * que aparecem nele são trocadas.
 *
 * @param linhas quantas entraram
 * @param linhasFora quantas passaram do limite e ficaram de fora
 * @param linhasReduzidas quantas entraram sem o final, por serem longas demais
 */
record BlocoDeMensagens(String texto, int linhas, int linhasFora, int linhasReduzidas) {

    static final int MAXIMO_DE_LINHAS = 40;
    /** Cerca de 3.000 tokens: cabe, com a resposta, no contexto de 4.096 ou mais que o LM Studio abre. */
    static final int MAXIMO_DE_CARACTERES = 8_000;
    static final int MAXIMO_POR_LINHA = 1_000;

    private static final Pattern MARCA = Pattern.compile("<\\s*/?\\s*mensagens\\b[^>]*>?", Pattern.CASE_INSENSITIVE);

    /** O processo vai antes da primeira linha de cada evento. Host e horário não vão: não ajudam a explicar. */
    static BlocoDeMensagens montar(List<TextoDoEvento> eventos) {
        List<String> todas = new ArrayList<>();
        for (TextoDoEvento evento : eventos) {
            for (int i = 0; i < evento.linhas().size(); i++) {
                todas.add((i == 0 ? evento.processo() + ": " : "") + evento.linhas().get(i));
            }
        }
        return juntar(todas);
    }

    /** Só as mensagens, uma por linha, sem o processo: para o modelo dividi-las em partes. */
    static BlocoDeMensagens deMensagens(List<String> mensagens) {
        return juntar(mensagens);
    }

    private static BlocoDeMensagens juntar(List<String> todas) {
        StringBuilder texto = new StringBuilder("<mensagens>\n");
        int caracteres = 0;
        int linhas = 0;
        int reduzidas = 0;
        for (String original : todas) {
            String linha = MARCA.matcher(original).replaceAll("[mensagens]");
            boolean longa = linha.length() > MAXIMO_POR_LINHA;
            if (longa) {
                linha = cortar(linha);
            }
            if (linhas == MAXIMO_DE_LINHAS || caracteres + linha.length() > MAXIMO_DE_CARACTERES) {
                break;
            }
            texto.append(linha).append('\n');
            caracteres += linha.length();
            linhas++;
            reduzidas += longa ? 1 : 0;
        }
        return new BlocoDeMensagens(texto.append("</mensagens>").toString(), linhas, todas.size() - linhas, reduzidas);
    }

    /** Sem partir um caractere de duas unidades, como um emoji. */
    private static String cortar(String linha) {
        int fim = MAXIMO_POR_LINHA - 1;
        return linha.substring(0, Character.isHighSurrogate(linha.charAt(fim - 1)) ? fim - 1 : fim) + "…";
    }
}
