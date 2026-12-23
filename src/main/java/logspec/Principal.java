package logspec;

import io.quarkus.runtime.Quarkus;
import io.quarkus.runtime.annotations.QuarkusMain;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Com {@code analisar}, só analisa e sai, sem iniciar o Quarkus: não abre porta nem precisa de banco. */
@QuarkusMain
public class Principal {

    public static void main(String... args) {
        if (args.length == 0 || !args[0].equals("analisar")) {
            Quarkus.run(args);
            return;
        }
        // UTF-8 sempre: a codificação padrão do terminal poderia estragar o JSON redirecionado para um arquivo.
        PrintStream saida = new PrintStream(new FileOutputStream(FileDescriptor.out), false, StandardCharsets.UTF_8);
        PrintStream erros = new PrintStream(new FileOutputStream(FileDescriptor.err), true, StandardCharsets.UTF_8);
        int codigo = new LinhaDeComando(saida, erros).analisar(Arrays.asList(args).subList(1, args.length));
        saida.flush();
        System.exit(codigo);
    }
}
