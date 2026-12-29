package logspec.enviador;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** O jar pronto, em outro processo, como na máquina remota. */
final class Enviador {

    private static final long LIMITE_EM_MINUTOS = 10;

    record Saida(int codigo, String texto) {
    }

    private Enviador() {
    }

    static Process iniciar(List<String> opcoesDoJava, String... argumentos) {
        List<String> comando = new ArrayList<>(List.of(System.getProperty("java.do.enviador"), "-Xmx64m"));
        comando.addAll(opcoesDoJava);
        comando.addAll(List.of("-jar", Path.of(System.getProperty("jar.do.enviador")).toString()));
        comando.addAll(List.of(argumentos));
        try {
            return new ProcessBuilder(comando).redirectErrorStream(true).start();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static Saida esperar(Process processo) {
        try (var texto = processo.getInputStream()) {
            String tudo = new String(texto.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            if (!processo.waitFor(LIMITE_EM_MINUTOS, TimeUnit.MINUTES)) {
                processo.destroyForcibly();
                throw new IllegalStateException("O enviador não terminou. Saída: " + tudo);
            }
            return new Saida(processo.exitValue(), tudo);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    static Saida rodar(String... argumentos) {
        return esperar(iniciar(List.of(), argumentos));
    }
}
