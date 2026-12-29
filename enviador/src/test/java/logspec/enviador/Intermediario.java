package logspec.enviador;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/** Fica entre o enviador e o servidor, para o teste agir antes ou depois de uma página ser gravada. */
final class Intermediario implements AutoCloseable {

    /** @return falso para fechar a conexão sem responder */
    @FunctionalInterface
    interface Acao {
        boolean agir(int pagina);
    }

    private final HttpServer http;
    private final ExecutorService tarefas = Executors.newCachedThreadPool();
    private final HttpClient cliente = HttpClient.newHttpClient();
    private final AtomicInteger paginas = new AtomicInteger();
    volatile Acao antes = pagina -> true;
    volatile Acao depois = pagina -> true;

    Intermediario(URI servidor) throws IOException {
        http = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        http.setExecutor(tarefas);
        http.createContext("/", troca -> {
            try (troca) {
                byte[] corpo = troca.getRequestBody().readAllBytes();
                boolean ehPagina = "POST".equals(troca.getRequestMethod());
                int pagina = ehPagina ? paginas.incrementAndGet() : 0;
                if (ehPagina && !antes.agir(pagina)) {
                    return;
                }
                HttpRequest.Builder pedido = HttpRequest.newBuilder(servidor.resolve(troca.getRequestURI()))
                        .header("Authorization", troca.getRequestHeaders().getFirst("Authorization"))
                        .method(troca.getRequestMethod(), BodyPublishers.ofByteArray(corpo));
                if (ehPagina) {
                    pedido.header("Content-Type", troca.getRequestHeaders().getFirst("Content-Type"));
                }
                HttpResponse<byte[]> resposta = cliente.send(pedido.build(), BodyHandlers.ofByteArray());
                if (ehPagina && !depois.agir(pagina)) {
                    return;
                }
                troca.sendResponseHeaders(resposta.statusCode(), resposta.body().length);
                troca.getResponseBody().write(resposta.body());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        http.start();
    }

    URI endereco() {
        return URI.create("http://127.0.0.1:" + http.getAddress().getPort());
    }

    /** Quantas páginas chegaram, mesmo as recusadas. */
    int paginas() {
        return paginas.get();
    }

    @Override
    public void close() {
        http.stop(0);
        tarefas.shutdownNow();
    }
}
