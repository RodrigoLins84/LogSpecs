package logspec.enviador;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/** Uma máquina remota: a pasta dos logs, a configuração e o estado, com um log novo no servidor. */
final class Maquina {

    final Path syslog;
    final Path estado;
    /** Nulo para não ir na configuração. */
    Path rotacionados;
    final Servidor servidor;
    final Servidor.Log log;
    private final Path configuracao;

    Maquina(Path pasta) throws Exception {
        this(pasta, Servidor.iniciado());
    }

    Maquina(Path pasta, Servidor servidor) throws Exception {
        this.servidor = servidor;
        log = servidor.criarLog();
        Path raiz = Files.createTempDirectory(pasta, "maquina");
        syslog = Files.createDirectory(raiz.resolve("log")).resolve("syslog");
        estado = raiz.resolve("a.estado");
        configuracao = raiz.resolve("a.properties");
    }

    Path rotacionado(String sufixo) {
        return syslog.resolveSibling("syslog" + sufixo);
    }

    void acrescentar(String texto) throws IOException {
        Files.writeString(syslog, texto, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    void acrescentar(List<String> linhas) throws IOException {
        acrescentar(String.join("\n", linhas) + "\n");
    }

    void renomear(Path de, Path para) throws IOException {
        Files.move(de, para, StandardCopyOption.REPLACE_EXISTING);
    }

    /** Como o logrotate: o compactado substitui o original. */
    void compactar(Path arquivo) throws IOException {
        Files.write(arquivo.resolveSibling(arquivo.getFileName() + ".gz"), Arquivos.gzip(Files.readAllBytes(arquivo)));
        Files.delete(arquivo);
    }

    Process iniciar(URI endereco, String... opcoesDoJava) throws IOException {
        Files.writeString(configuracao, "servidor=" + endereco + "\nchave=" + log.chave() + "\narquivo=" + syslog
                + "\nestado=" + estado + "\n" + (rotacionados == null ? "" : "rotacionados=" + rotacionados + "\n"), StandardCharsets.UTF_8);
        List<String> opcoes = new java.util.ArrayList<>(List.of(opcoesDoJava));
        opcoes.add("-D" + Principal.PROPRIEDADE_DA_ESPERA + "=10");
        return Enviador.iniciar(opcoes, configuracao.toString());
    }

    /** @return o que o enviador escreveu */
    String enviar() throws IOException {
        return enviar(servidor);
    }

    String enviar(Servidor destino) throws IOException {
        Enviador.Saida saida = Enviador.esperar(iniciar(destino.endereco()));
        assertEquals(0, saida.codigo(), saida.texto());
        return saida.texto();
    }

    /**
     * Mata o processo, como em uma queda de energia, quando ele envia uma página.
     *
     * @param gravada se o servidor chega a gravá-la
     * @return se o envio chegou a essa página
     */
    boolean enviarEMatar(int naPagina, boolean gravada) throws Exception {
        try (Intermediario meio = new Intermediario(servidor.endereco())) {
            var processo = new AtomicReference<Process>();
            Intermediario.Acao matar = pagina -> {
                if (pagina != naPagina) {
                    return true;
                }
                while (processo.get() == null) {
                    Thread.onSpinWait();
                }
                processo.get().destroyForcibly().onExit().join();
                return false;
            };
            if (gravada) {
                meio.depois = matar;
            } else {
                meio.antes = matar;
            }
            processo.set(iniciar(meio.endereco()));
            Enviador.Saida saida = Enviador.esperar(processo.get());
            boolean morreu = meio.paginas() >= naPagina;
            assertEquals(morreu ? 128 + 9 : 0, saida.codigo(), saida.texto());
            return morreu;
        }
    }

    void conferir(List<String> esperadas) throws Exception {
        List<String> gravadas = servidor.linhas(log);
        assertEquals(esperadas.size(), gravadas.size());
        assertEquals(esperadas, gravadas);
    }
}
