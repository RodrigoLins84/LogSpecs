package logspec.assistente;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import logspec.Api;

/** Imita os dois endereços do LM Studio que o logspec usa, com respostas boas e ruins. */
final class LmStudioFalso implements AutoCloseable {

    static final String MODELOS = """
            {"object": "list", "data": [{"id": "google/gemma-4-12b", "object": "model"},
             {"id": "google/gemma-3-1b", "object": "model"},
             {"id": "text-embedding-nomic-embed-text-v1.5", "object": "model"}]}""";

    /** O que fazer com um pedido. */
    @FunctionalInterface
    interface Resposta {
        void responder(HttpExchange troca) throws IOException;
    }

    /** @param corpo como chegou, em JSON */
    record Pedido(String metodo, String caminho, String corpo) {
    }

    private final HttpServer servidor;
    private final ExecutorService linhas = Executors.newVirtualThreadPerTaskExecutor();
    private final CountDownLatch fim = new CountDownLatch(1);
    private final CountDownLatch desistencia = new CountDownLatch(1);
    private final BlockingQueue<Pedido> pedidos = new LinkedBlockingQueue<>();
    private volatile Resposta modelos = json(200, MODELOS);
    private volatile Resposta conversa = texto("Resposta de teste");

    LmStudioFalso() {
        try {
            servidor = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        servidor.setExecutor(linhas);
        servidor.createContext("/", this::atender);
        servidor.start();
    }

    private void atender(HttpExchange troca) throws IOException {
        try (troca) {
            String caminho = troca.getRequestURI().getPath();
            pedidos.add(new Pedido(troca.getRequestMethod(), caminho,
                    new String(troca.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
            switch (troca.getRequestMethod() + " " + caminho) {
                case "GET /v1/models" -> modelos.responder(troca);
                case "POST /v1/chat/completions" -> conversa.responder(troca);
                // O LM Studio responde 200 também para um caminho que não existe.
                default -> json(200, "{\"error\": \"Unexpected endpoint or method. (GET " + caminho + ")\"}")
                        .responder(troca);
            }
        }
    }

    LmStudioFalso aoListar(Resposta resposta) {
        modelos = resposta;
        return this;
    }

    LmStudioFalso aoConversar(Resposta resposta) {
        conversa = resposta;
        return this;
    }

    /** Uma resposta para cada pedido, na ordem. A última vale também para os seguintes. */
    static Resposta emSequencia(Resposta... respostas) {
        AtomicInteger proxima = new AtomicInteger();
        return troca -> respostas[Math.min(proxima.getAndIncrement(), respostas.length - 1)].responder(troca);
    }

    String endereco() {
        return "http://127.0.0.1:" + servidor.getAddress().getPort() + "/v1";
    }

    /** O próximo pedido ainda não lido. */
    Pedido pedido() throws InterruptedException {
        Pedido pedido = pedidos.poll(10, TimeUnit.SECONDS);
        if (pedido == null) {
            throw new AssertionError("Nenhum pedido chegou ao servidor falso");
        }
        return pedido;
    }

    boolean semPedidos() {
        return pedidos.isEmpty();
    }

    /** @return verdadeiro se quem pediu fechou a conexão durante uma {@link #demora} */
    boolean desistiram() throws InterruptedException {
        return desistencia.await(10, TimeUnit.SECONDS);
    }

    static Resposta json(int situacao, String corpo) {
        return troca -> {
            byte[] bytes = corpo.getBytes(StandardCharsets.UTF_8);
            troca.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
            troca.sendResponseHeaders(situacao, bytes.length);
            troca.getResponseBody().write(bytes);
        };
    }

    static Resposta texto(String conteudo) {
        return texto(conteudo, "stop");
    }

    static Resposta texto(String conteudo, String motivoDoFim) {
        return json(200, Api.JSON.valueToTree(Map.of("choices", new Object[] {Map.of(
                "index", 0, "finish_reason", motivoDoFim,
                "message", Map.of("role", "assistant", "content", conteudo))})).toString());
    }

    static Resposta redirecionamento(String destino) {
        return troca -> {
            troca.getResponseHeaders().add("Location", destino);
            troca.sendResponseHeaders(302, -1);
        };
    }

    /** Fecha a conexão sem responder. */
    static Resposta queda() {
        return troca -> {
            throw new IOException("queda simulada");
        };
    }

    /** Manda os cabeçalhos e depois um espaço de cada vez, sem nunca terminar. */
    Resposta demora() {
        return troca -> {
            troca.sendResponseHeaders(200, 0);
            OutputStream saida = troca.getResponseBody();
            try {
                while (!fim.await(20, TimeUnit.MILLISECONDS)) {
                    saida.write(' ');
                    saida.flush();
                }
            } catch (IOException e) {
                desistencia.countDown();
                throw e;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        };
    }

    /** Aceita o pedido e não manda nada, nem os cabeçalhos. */
    Resposta silencio() {
        return troca -> {
            try {
                fim.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        };
    }

    @Override
    public void close() {
        fim.countDown();
        servidor.stop(0);
        linhas.shutdownNow();
    }
}
