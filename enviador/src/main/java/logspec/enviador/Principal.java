package logspec.enviador;

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

/** Envia o que há de novo em um log e termina. Serve para o cron e para a linha de comando. */
public final class Principal {

    static final int SUCESSO = 0;
    static final int FALHA = 1;

    private Principal() {
    }

    public static void main(String[] args) {
        // No cron não há idioma definido, e os acentos sairiam como "?".
        PrintStream saida = new PrintStream(System.out, true, StandardCharsets.UTF_8);
        PrintStream erros = new PrintStream(System.err, true, StandardCharsets.UTF_8);
        System.exit(executar(args, saida, erros));
    }

    static int executar(String[] args, PrintStream saida, PrintStream erros) {
        if (args.length != 1) {
            erros.println("Uso: java -Xmx64m -jar enviador.jar CONFIGURACAO.properties");
            return FALHA;
        }
        return SUCESSO;
    }
}
