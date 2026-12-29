package logspec.enviador;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Queue;

/** Responde o que o teste combinou, na ordem. Código 0 fecha a conexão sem responder. */
final class ServidorFalso implements AutoCloseable {

    private static final ObjectMapper JSON = new ObjectMapper();

    private record Resposta(int codigo, String corpo) {
    }

    private final HttpServer http;
    private final Queue<Resposta> respostas = new ArrayDeque<>();
    final List<JsonNode> pedidos = Collections.synchronizedList(new ArrayList<>());
    final List<String> chaves = Collections.synchronizedList(new ArrayList<>());

    ServidorFalso() throws IOException {
        http = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        http.createContext("/", troca -> {
            try (troca) {
                pedidos.add(JSON.readTree(troca.getRequestBody().readAllBytes()));
                chaves.add(troca.getRequestHeaders().getFirst("Authorization"));
                Resposta resposta;
                synchronized (respostas) {
                    resposta = respostas.remove();
                }
                if (resposta.codigo() != 0) {
                    byte[] corpo = resposta.corpo().getBytes(StandardCharsets.UTF_8);
                    troca.sendResponseHeaders(resposta.codigo(), corpo.length);
                    troca.getResponseBody().write(corpo);
                }
            }
        });
        http.start();
    }

    ServidorFalso responder(int codigo, String corpo) {
        synchronized (respostas) {
            respostas.add(new Resposta(codigo, corpo));
        }
        return this;
    }

    ServidorFalso responder(int codigo, Marcador marcador) {
        return responder(codigo, new String(Json.marcador(marcador), StandardCharsets.UTF_8));
    }

    URI endereco() {
        return URI.create("http://127.0.0.1:" + http.getAddress().getPort());
    }

    @Override
    public void close() {
        http.stop(0);
    }
}
