package logspec;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Com o aplicativo aberto para a rede, acessa pelo endereço de rede desta máquina, que não é loopback. */
@QuarkusTest
@TestProfile(FiltroDeOrigemTest.AbertoParaARede.class)
@WithTestResource(BancoDeTeste.class)
class FiltroDeOrigemTest {

    public static class AbertoParaARede implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("quarkus.http.host", "0.0.0.0");
        }
    }

    @ConfigProperty(name = "quarkus.http.test-port")
    int porta;

    private String endereco;

    @BeforeEach
    void enderecoDeRede() throws SocketException {
        Optional<String> rede = NetworkInterface.networkInterfaces().flatMap(NetworkInterface::inetAddresses)
                .filter(e -> e instanceof Inet4Address && !e.isLoopbackAddress())
                .map(InetAddress::getHostAddress).findFirst();
        assumeTrue(rede.isPresent(), "esta máquina não tem endereço de rede");
        endereco = rede.get();
    }

    @Test
    void deForaSoARecepcaoResponde() throws IOException {
        for (String caminho : List.of("/", "/regras", "/index.html", "/api", "/api/logs", "/api/conjuntos",
                "/api/analises", "/api/assistente/configuracao", "/q/health", "/q/openapi", "/q/swagger-ui",
                "/api/recepcao", "/api/recepcao/", "/api/recepcaox/paginas", "/API/recepcao/paginas",
                "/api/recepcao/../logs", "/api/recepcao/%2e%2e/logs", "/api/recepcao/..%2flogs",
                "/api/recepcao/..;/logs", "/api/recepcao//../logs", "//api/logs", "/./api/logs",
                "/%61pi/logs", "/api/logs?x=/api/recepcao/marcador", "http://localhost/api/logs")) {
            assertEquals(403, situacao("GET", caminho), caminho);
        }
        for (String metodo : List.of("POST", "PUT", "DELETE", "OPTIONS", "HEAD")) {
            assertEquals(403, situacao(metodo, "/api/logs"), metodo);
        }
        given().baseUri("http://" + endereco).get("/api/logs").then().statusCode(403)
                .contentType("application/problem+json").body("detail", containsString("recepção"));
        // Chega à recepção, que pede a chave.
        assertEquals(401, situacao("GET", "/api/recepcao/marcador"));
        assertEquals(401, situacao("POST", "/api/recepcao/paginas"));
    }

    @Test
    void cabecalhoNaoMudaAOrigem() {
        for (String nome : List.of("X-Forwarded-For", "Forwarded", "X-Real-IP", "Host")) {
            String valor = nome.equals("Forwarded") ? "for=127.0.0.1" : "127.0.0.1";
            given().baseUri("http://" + endereco).header(nome, valor).get("/api/logs").then().statusCode(403);
        }
    }

    @Test
    void daPropriaMaquinaTudoResponde() {
        given().baseUri("http://127.0.0.1").get("/api/logs").then().statusCode(200);
        given().baseUri("http://127.0.0.1").get("/q/health").then().statusCode(200);
    }

    /** Direto no soquete, porque um cliente HTTP arrumaria o caminho antes de enviar. */
    private int situacao(String metodo, String caminho) throws IOException {
        try (Socket soquete = new Socket(endereco, porta)) {
            soquete.setSoTimeout(10_000);
            soquete.getOutputStream().write((metodo + " " + caminho + " HTTP/1.1\r\nHost: localhost\r\n"
                    + "Content-Length: 0\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            var resposta = new BufferedReader(
                    new InputStreamReader(soquete.getInputStream(), StandardCharsets.US_ASCII));
            return Integer.parseInt(resposta.readLine().split(" ")[1]);
        }
    }
}
