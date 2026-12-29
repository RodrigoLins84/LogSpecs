package logspec.enviador;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * O {@code copia-de-seguranca.sh} com os bancos do {@code banco-local.sh}, como na instalação. Usa o PostgreSQL da
 * máquina: o embutido dos outros testes não traz o {@code pg_dump}.
 */
class CopiaDeSegurancaIT {

    private static final Path RAIZ = Path.of("..").toAbsolutePath().normalize();

    @TempDir
    Path pasta;

    private Instalacao original;
    private Instalacao nova;

    @BeforeEach
    void iniciarBancos() throws Exception {
        original = new Instalacao(pasta.resolve("original"));
        nova = new Instalacao(pasta.resolve("nova"));
    }

    @AfterEach
    void parar() throws Exception {
        for (Instalacao instalacao : new Instalacao[] {original, nova}) {
            if (instalacao != null) {
                instalacao.parar();
            }
        }
    }

    @Test
    void restauraRegrasAnalisesELogsEOEnviadorContinuaSemPerdaNemRepeticao() throws Exception {
        Servidor servidor = original.servidor();
        Maquina maquina = new Maquina(pasta, servidor);
        maquina.acrescentar(EnvioIT.linhas(0, 2500));
        maquina.enviar();
        String analise = analisar(servidor);
        List<String> consultas = List.of("/api/conjuntos", "/api/tipos-de-log", "/api/logs", "/api/analises",
                "/api/analises/" + analise + "/eventos", "/api/analises/" + analise + "/relatorio");
        List<JsonNode> antes = consultar(servidor, consultas);

        // Com o aplicativo no ar.
        Path copias = pasta.resolve("copias");
        original.script("copia-de-seguranca.sh", 0, "criar", copias.toString());
        Path copia;
        try (Stream<Path> conteudo = Files.list(copias)) {
            List<Path> criadas = conteudo.toList();
            assertEquals(1, criadas.size(), criadas::toString);
            copia = criadas.getFirst();
        }
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(copia)));

        // O estado do enviador passa à frente do que está na cópia.
        maquina.acrescentar(EnvioIT.linhas(2500, 4000));
        maquina.enviar();
        maquina.conferir(EnvioIT.linhas(0, 4000));
        servidor.parar();

        nova.script("copia-de-seguranca.sh", 0, "restaurar", copia.toString());
        Servidor restaurado = nova.servidor();
        assertEquals(antes, consultar(restaurado, consultas));
        assertEquals(EnvioIT.linhas(0, 2500), restaurado.linhas(maquina.log));
        // Precisa do arquivo enviado, e não só do banco.
        assertTrue(restaurado.obter("/api/analises/" + analise + "/linhas").get("linhas").size() > 0);

        maquina.acrescentar(EnvioIT.linhas(4000, 4100));
        maquina.enviar(restaurado);
        assertEquals(EnvioIT.linhas(0, 4100), restaurado.linhas(maquina.log));

        // Um banco com dados nunca é sobrescrito.
        String recusa = nova.script("copia-de-seguranca.sh", 1, "restaurar", copia.toString());
        assertTrue(recusa.contains("O banco não está vazio"), recusa);
        assertEquals(EnvioIT.linhas(0, 4100), restaurado.linhas(maquina.log));
    }

    @Test
    void copiaDanificadaNaoMudaNada() throws Exception {
        Path falsa = Files.writeString(pasta.resolve("falsa.tar"), "isto não é uma cópia");
        String saida = nova.script("copia-de-seguranca.sh", 1, "restaurar", falsa.toString());
        assertTrue(saida.contains("não é uma cópia de segurança"), saida);
        // O banco continua vazio: a restauração seguinte ainda chega a ler o arquivo.
        assertEquals(saida, nova.script("copia-de-seguranca.sh", 1, "restaurar", falsa.toString()));
    }

    private static List<JsonNode> consultar(Servidor servidor, List<String> caminhos) throws Exception {
        List<JsonNode> respostas = new ArrayList<>();
        for (String caminho : caminhos) {
            JsonNode resposta = servidor.obter(caminho);
            assertNotEquals(0, resposta.size(), caminho);
            respostas.add(resposta);
        }
        return respostas;
    }

    private static String analisar(Servidor servidor) throws Exception {
        String conjunto = servidor.obter("/api/conjuntos").get(0).get("id").asText();
        String versao = servidor.obter("/api/conjuntos/" + conjunto + "/versoes/1").get("id").asText();
        String log = Files.readString(RAIZ.resolve("examples/syslog-orangepi.log"));
        String corpo = parte("versaoRegrasId", versao) + parte("dataReferencia", "2026-09-08")
                + "--limite\r\nContent-Disposition: form-data; name=\"arquivos\"; filename=\"syslog\"\r\n"
                + "Content-Type: text/plain\r\n\r\n" + log + "\r\n--limite--\r\n";
        String id = servidor.enviar("/api/analises", "multipart/form-data; boundary=limite", corpo, 202)
                .get("id").asText();
        long limite = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (!servidor.obter("/api/analises/" + id).get("situacao").asText().equals("CONCLUIDA")) {
            assertTrue(System.nanoTime() < limite, "a análise não terminou");
            Thread.sleep(50);
        }
        return id;
    }

    private static String parte(String nome, String valor) {
        return "--limite\r\nContent-Disposition: form-data; name=\"" + nome + "\"\r\n\r\n" + valor + "\r\n";
    }

    /** Um banco e uma pasta de arquivos só dela. */
    private static final class Instalacao {

        private final Path pasta;
        private final int porta = Servidor.portaLivre();
        private Servidor servidor;

        Instalacao(Path pasta) throws Exception {
            this.pasta = Files.createDirectories(pasta);
            script("banco-local.sh", 0, "iniciar");
        }

        Servidor servidor() throws Exception {
            servidor = new Servidor(new Servidor.Banco("jdbc:postgresql://127.0.0.1:" + porta + "/logspec", "logspec",
                    "logspec"), pasta);
            return servidor;
        }

        void parar() throws Exception {
            if (servidor != null) {
                servidor.parar();
            }
            script("banco-local.sh", 0, "parar");
        }

        /** @return o que o script escreveu */
        String script(String nome, int esperado, String... argumentos) throws IOException, InterruptedException {
            List<String> comando = new ArrayList<>(List.of(RAIZ.resolve(nome).toString()));
            comando.addAll(List.of(argumentos));
            Path saida = Files.createTempFile(pasta, "script", ".txt");
            ProcessBuilder script = new ProcessBuilder(comando).redirectErrorStream(true)
                    .redirectOutput(saida.toFile());
            script.environment().putAll(java.util.Map.of("LOGSPEC_DB_PASTA", pasta.resolve("postgres").toString(),
                    "LOGSPEC_DB_PORTA", String.valueOf(porta),
                    "LOGSPEC_ARQUIVOS", pasta.resolve("dados/arquivos").toString()));
            script.environment().remove("LOGSPEC_DB_URL");
            script.environment().merge("PATH", programasDoPostgres(), (atual, extra) -> atual + extra);
            int codigo = script.start().waitFor();
            String texto = Files.readString(saida, StandardCharsets.UTF_8);
            assertEquals(esperado, codigo, texto);
            return texto;
        }

        /** No Ubuntu, ficam fora do PATH. */
        private static String programasDoPostgres() throws IOException {
            Path raiz = Path.of("/usr/lib/postgresql");
            if (!Files.isDirectory(raiz)) {
                return "";
            }
            try (Stream<Path> versoes = Files.list(raiz)) {
                return String.join("", versoes.map(v -> ":" + v.resolve("bin")).toList());
            }
        }
    }
}
