package logspec.desempenho;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Log sintético e sempre igual: leituras, stack traces, falhas do kernel, rajadas e mensagens sem regra. */
final class LogGerado {

    private static final DateTimeFormatter HORARIO = DateTimeFormatter.ofPattern("MMM ppd HH:mm:ss", Locale.ENGLISH);
    private static final String JAVA = "standalone.sh[2609]: ";
    private static final int LINHAS_POR_BLOCO = 20;

    private LogGerado() {
    }

    /** @param linhas múltiplo de 20 */
    static Path criar(Path arquivo, int linhas) throws IOException {
        LocalDateTime horario = LocalDateTime.parse("2026-03-01T00:00:00");
        try (BufferedWriter saida = Files.newBufferedWriter(arquivo)) {
            for (int bloco = 0; bloco < linhas / LINHAS_POR_BLOCO; bloco++) {
                String inicio = HORARIO.format(horario) + " orangepipcplus ";
                String java = inicio + JAVA;
                String cabecalho = java + "#033[0m" + horario.toLocalTime().format(
                        DateTimeFormatter.ofPattern("HH:mm:ss")) + ",101 ";
                String kernel = inicio + "kernel: [" + bloco + ".5] ";
                String[] textos = {
                    cabecalho + "INFO  [stdout] (default task-1) lendo " + bloco % 5000 + " para  pino 13",
                    cabecalho + "INFO  [stdout] (AppDemo Thread Pool 1 !)  achou iface tun0",
                    cabecalho + "INFO  [stdout] (AppDemo Thread Pool 1 !) Regras do fail Over atualizadas",
                    cabecalho + "ERROR [a.B] (t1) Falha " + bloco + ": java.lang.IllegalStateException: banco",
                    java + "#011at a.B.c(B.java:1)",
                    inicio + "CRON[" + bloco + "]: (root) CMD (/root/redeploy.sh)",
                    java + "#011at a.B.d(B.java:2)",
                    java + "Caused by: java.net.ConnectException: recusada",
                    java + "#011... 3 more",
                    kernel + "Unable to handle kernel paging request at " + bloco,
                    kernel + "Internal error: Oops",
                    kernel + "---[ end trace " + bloco + " ]---",
                    kernel + "eth0: link down, transmission failed after 3 retries",
                    kernel + "eth0: link down, transmission failed after 3 retries",
                    kernel + "eth0: link down, transmission failed after 3 retries",
                    kernel + "eth" + bloco + ": link down, transmission failed after 3 retries",
                    inicio + "sshd[" + bloco + "]: Failed password for root port " + bloco,
                    inicio + "outro: mensagem sem regra número " + bloco,
                    "linha sem cabeçalho " + bloco,
                    inicio + "systemd[1]: Started job " + bloco,
                };
                for (String texto : textos) {
                    saida.write(texto);
                    saida.write('\n');
                }
                horario = horario.plusSeconds(11);
            }
        }
        return arquivo;
    }
}
