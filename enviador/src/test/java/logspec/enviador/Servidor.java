package logspec.enviador;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** O logspec empacotado, em outro processo e com um banco temporário. */
final class Servidor {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Duration LIMITE_DO_INICIO = Duration.ofMinutes(1);
    private static Servidor unico;

    private final HttpClient http = HttpClient.newHttpClient();
    private final Banco banco;
    private final Process processo;
    private final URI endereco;
    private String tipo;

    record Banco(String url, String usuario, String senha) {
    }

    record Log(String id, String chave) {
    }

    /** @param pasta do servidor, com os arquivos enviados em {@code dados/arquivos} */
    Servidor(Banco banco, Path pasta) throws Exception {
        this.banco = banco;
        Path jar = Path.of(System.getProperty("jar.do.servidor")).toRealPath();
        Files.createDirectories(pasta);
        int porta = portaLivre();
        endereco = URI.create("http://127.0.0.1:" + porta);
        ProcessBuilder comando = new ProcessBuilder(System.getProperty("java.home") + "/bin/java",
                "-Dquarkus.http.port=" + porta, "-jar", jar.toString()).directory(pasta.toFile())
                .redirectErrorStream(true).redirectOutput(pasta.resolve("servidor.log").toFile());
        comando.environment().putAll(Map.of("LOGSPEC_DB_URL", banco.url(),
                "LOGSPEC_DB_USUARIO", banco.usuario(), "LOGSPEC_DB_SENHA", banco.senha()));
        processo = comando.start();
        esperarInicio(pasta);
    }

    static int portaLivre() throws IOException {
        try (ServerSocket livre = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            return livre.getLocalPort();
        }
    }

    /** Um só para quase todos os testes, encerrado com a JVM. */
    static synchronized Servidor iniciado() throws Exception {
        if (unico == null) {
            EmbeddedPostgres postgres = EmbeddedPostgres.start();
            unico = new Servidor(new Banco(postgres.getJdbcUrl("postgres", "postgres"), "postgres", "postgres"),
                    Path.of("target/servidor").toAbsolutePath());
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                try {
                    unico.parar();
                    postgres.close();
                } catch (IOException | InterruptedException e) {
                    e.printStackTrace();
                }
            }));
        }
        return unico;
    }

    void parar() throws InterruptedException {
        processo.destroy();
        processo.waitFor();
    }

    /** O tipo é criado no primeiro uso: um servidor restaurado não pode ganhar nada. */
    private String tipo() throws Exception {
        if (tipo == null) {
            ObjectNode regras = (ObjectNode) JSON.readTree(Path.of("../examples/orangepi.regras.json").toFile());
            String conjunto = criar("/api/conjuntos", Map.of("regras", regras.put("nome", "enviador")))
                    .get("conjuntoId").asText();
            tipo = criar("/api/tipos-de-log", Map.of("nome", "enviador", "conjuntoId", conjunto)).get("id").asText();
        }
        return tipo;
    }

    URI endereco() {
        return endereco;
    }

    Log criarLog() throws Exception {
        JsonNode criado = criar("/api/logs", Map.of("nome", "syslog", "maquina", "m-" + UUID.randomUUID(),
                "caminho", "/var/log/syslog", "tipoId", tipo()));
        return new Log(criado.get("log").get("id").asText(), criado.get("chave").asText());
    }

    /** Os textos gravados, na ordem de chegada. */
    List<String> linhas(Log log) throws SQLException {
        return consultar("select texto from linha_log where log_id = ?::uuid order by numero", log);
    }

    List<String> horarios(Log log) throws SQLException {
        return consultar("select horario::text from linha_log where log_id = ?::uuid order by numero", log);
    }

    long quantas(Log log) throws SQLException {
        return Long.parseLong(consultar("select count(*)::text from linha_log where log_id = ?::uuid", log).getFirst());
    }

    private List<String> consultar(String sql, Log log) throws SQLException {
        try (Connection conexao = DriverManager.getConnection(banco.url(), banco.usuario(), banco.senha());
                PreparedStatement consulta = conexao.prepareStatement(sql)) {
            consulta.setString(1, log.id());
            List<String> linhas = new ArrayList<>();
            try (ResultSet resultado = consulta.executeQuery()) {
                while (resultado.next()) {
                    linhas.add(resultado.getString(1));
                }
            }
            return linhas;
        }
    }

    JsonNode obter(String caminho) throws Exception {
        HttpResponse<String> resposta = http.send(HttpRequest.newBuilder(endereco.resolve(caminho)).build(),
                BodyHandlers.ofString());
        if (resposta.statusCode() != 200) {
            throw new IllegalStateException(resposta.statusCode() + ": " + resposta.body());
        }
        return JSON.readTree(resposta.body());
    }

    JsonNode enviar(String caminho, String tipoDoCorpo, String corpo, int esperada) throws Exception {
        HttpResponse<String> resposta = http.send(HttpRequest.newBuilder(endereco.resolve(caminho))
                .header("Content-Type", tipoDoCorpo).POST(BodyPublishers.ofString(corpo)).build(),
                BodyHandlers.ofString());
        if (resposta.statusCode() != esperada) {
            throw new IllegalStateException(resposta.statusCode() + ": " + resposta.body());
        }
        return JSON.readTree(resposta.body());
    }

    private JsonNode criar(String caminho, Object corpo) throws Exception {
        return enviar(caminho, "application/json", JSON.writeValueAsString(corpo), 201);
    }

    private void esperarInicio(Path pasta) throws InterruptedException {
        long limite = System.nanoTime() + LIMITE_DO_INICIO.toNanos();
        while (System.nanoTime() < limite && processo.isAlive()) {
            try {
                HttpRequest saude = HttpRequest.newBuilder(endereco.resolve("/q/health")).build();
                if (http.send(saude, BodyHandlers.discarding()).statusCode() == 200) {
                    return;
                }
            } catch (IOException e) {
                // Ainda não está escutando.
            }
            Thread.sleep(100);
        }
        throw new IllegalStateException("O servidor não iniciou. Veja " + pasta.resolve("servidor.log"));
    }
}
