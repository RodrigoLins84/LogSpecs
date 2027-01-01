package logspec.assistente;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.smallrye.mutiny.TimeoutException;
import io.smallrye.mutiny.Uni;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.regex.Pattern;
import logspec.erros.ErroApi;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * Conversa com o servidor do LM Studio. Não segue redirecionamentos, limita o tamanho da resposta e desfaz o pedido
 * quando quem espera desiste: ao ver a conexão fechada, o LM Studio para de gerar.
 */
@ApplicationScoped
public class ClienteLmStudio {

    static final int MAXIMO_DE_BYTES = 2_000_000;
    private static final double TEMPERATURA = 0.1;
    private static final int MAXIMO_DO_ERRO = 300;
    /** Alguns modelos escrevem o raciocínio dentro da resposta. */
    private static final Pattern RACIOCINIO = Pattern.compile("^\\s*<think>.*?(</think>|$)", Pattern.DOTALL);

    private final ObjectMapper json;
    private final Duration limiteDaLista;
    private final Duration limiteDaResposta;
    private final HttpClient http;

    ClienteLmStudio(ObjectMapper json,
            @ConfigProperty(name = "logspec.assistente.limite-da-lista") Duration limiteDaLista,
            @ConfigProperty(name = "logspec.assistente.limite-da-resposta") Duration limiteDaResposta) {
        this.json = json;
        this.limiteDaLista = limiteDaLista;
        this.limiteDaResposta = limiteDaResposta;
        this.http = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NEVER)
                // Sem isto, o cliente pede para mudar para HTTP/2, que o LM Studio não fala.
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(limiteDaLista)
                .build();
    }

    @PreDestroy
    void encerrar() {
        http.shutdownNow();
    }

    /** @param papel {@code system}, {@code user} ou {@code assistant} */
    public record Mensagem(String papel, String texto) {
    }

    /** @param cortada o modelo parou no limite de tokens, antes de terminar */
    public record Resposta(String texto, boolean cortada) {
    }

    /** Os modelos que conversam. Os de embeddings, que só geram vetores, ficam de fora. */
    public Uni<List<String>> modelos(String endereco) {
        HttpRequest pedido = HttpRequest.newBuilder(URI.create(endereco + "/models")).GET().build();
        return enviar(endereco, pedido, limiteDaLista).map(corpo -> {
            if (!corpo.path("data").isArray()) {
                throw estranha(endereco);
            }
            List<String> modelos = new ArrayList<>();
            corpo.get("data").forEach(m -> modelos.add(m.path("id").asText()));
            modelos.removeIf(m -> m.isBlank() || m.contains("embed"));
            return List.copyOf(modelos);
        });
    }

    public Uni<Resposta> conversar(String endereco, String modelo, List<Mensagem> mensagens, int maximoDeTokens) {
        return conversar(endereco, modelo, mensagens, maximoDeTokens, null);
    }

    /**
     * Deixa o modelo raciocinar antes de responder. Demora várias vezes mais.
     *
     * @param maximoDeTokens conta também o raciocínio
     */
    public Uni<Resposta> conversarRaciocinando(String endereco, String modelo, List<Mensagem> mensagens,
            int maximoDeTokens) {
        ObjectNode corpo = corpo(modelo, mensagens, maximoDeTokens);
        // Neste endereço o LM Studio recusa reasoning_effort "on", e os modelos só têm ligado e desligado.
        corpo.put("reasoning", "on");
        return conversar(endereco, corpo);
    }

    /** @param schema formato que a resposta precisa seguir, ou nulo para texto livre */
    public Uni<Resposta> conversar(String endereco, String modelo, List<Mensagem> mensagens, int maximoDeTokens,
            JsonNode schema) {
        ObjectNode corpo = corpo(modelo, mensagens, maximoDeTokens);
        // Com raciocínio, um modelo local de 12B levou 205 s para explicar uma linha. O LM Studio ignora "reasoning":
        // "off" neste endereço: só isto desliga.
        corpo.put("reasoning_effort", "none");
        if (schema != null) {
            ObjectNode formato = corpo.putObject("response_format").put("type", "json_schema").putObject("json_schema");
            formato.put("name", "resposta").put("strict", true).set("schema", schema);
        }
        return conversar(endereco, corpo);
    }

    private ObjectNode corpo(String modelo, List<Mensagem> mensagens, int maximoDeTokens) {
        return json.valueToTree(Map.of(
                "model", modelo,
                "temperature", TEMPERATURA,
                "stream", false,
                "max_tokens", maximoDeTokens,
                "messages", mensagens.stream().map(m -> Map.of("role", m.papel(), "content", m.texto())).toList()));
    }

    private Uni<Resposta> conversar(String endereco, ObjectNode corpo) {
        HttpRequest pedido = HttpRequest.newBuilder(URI.create(endereco + "/chat/completions"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(corpo.toString())).build();
        return enviar(endereco, pedido, limiteDaResposta).map(resposta -> {
            JsonNode escolha = resposta.path("choices").path(0);
            if (!escolha.path("message").isObject()) {
                throw estranha(endereco);
            }
            String texto = RACIOCINIO.matcher(escolha.path("message").path("content").asText("")).replaceFirst("");
            boolean cortada = "length".equals(escolha.path("finish_reason").asText());
            if (texto.isBlank()) {
                throw ErroApi.falhaNoAssistente(cortada
                        ? "O modelo gastou todo o limite de tokens raciocinando e não chegou a responder. Desligue o"
                                + " raciocínio dele no LM Studio ou escolha outro modelo em Configurações."
                        : "O modelo devolveu uma resposta vazia. Tente de novo ou escolha outro em Configurações.");
            }
            return new Resposta(texto.strip(), cortada);
        });
    }

    private Uni<JsonNode> enviar(String endereco, HttpRequest pedido, Duration limite) {
        // O limite do HttpRequest só vale até os cabeçalhos; este conta também o corpo.
        return Uni.createFrom().<HttpResponse<byte[]>>emitter(espera -> {
            CompletableFuture<HttpResponse<byte[]>> envio =
                    http.sendAsync(pedido, r -> new CorpoLimitado(MAXIMO_DE_BYTES));
            espera.onTermination(() -> envio.cancel(true));
            envio.whenComplete((resposta, erro) -> {
                if (erro == null) {
                    espera.complete(resposta);
                } else {
                    espera.fail(erro);
                }
            });
        }).ifNoItem().after(limite).fail()
                .onFailure().transform(erro -> explicar(endereco, limite, erro))
                .map(resposta -> ler(endereco, resposta));
    }

    private static ErroApi explicar(String endereco, Duration limite, Throwable erro) {
        Throwable causa = erro instanceof CompletionException && erro.getCause() != null ? erro.getCause() : erro;
        if (causa instanceof TimeoutException) {
            return ErroApi.assistenteDemorou("O LM Studio não terminou de responder em " + limite.toSeconds()
                    + " s. O modelo pode estar carregando: tente de novo, ou escolha um menor em Configurações.");
        }
        if (causa instanceof CorpoLimitado.GrandeDemaisException) {
            return ErroApi.falhaNoAssistente("A resposta de " + endereco + " é grande demais.");
        }
        return ErroApi.falhaNoAssistente("Sem conexão com o LM Studio em " + endereco
                + ". Abra o LM Studio, inicie o servidor local dele e confira o endereço em Configurações.");
    }

    private JsonNode ler(String endereco, HttpResponse<byte[]> resposta) {
        int situacao = resposta.statusCode();
        if (situacao >= 300 && situacao < 400) {
            throw ErroApi.falhaNoAssistente(endereco
                    + " respondeu com um redirecionamento, que o logspec não segue. Informe o endereço final.");
        }
        JsonNode corpo;
        try {
            corpo = json.readTree(new String(resposta.body(), StandardCharsets.UTF_8));
        } catch (JsonProcessingException e) {
            corpo = json.missingNode();
        }
        if (situacao != 200 || corpo.hasNonNull("error")) {
            String detalhe = corpo.path("error").path("message").asText(corpo.path("error").asText(""));
            throw ErroApi.falhaNoAssistente("O LM Studio recusou o pedido (HTTP " + situacao + ")"
                    + (detalhe.isBlank() ? "." : ": " + cortar(detalhe)));
        }
        return corpo;
    }

    private static ErroApi estranha(String endereco) {
        return ErroApi.falhaNoAssistente("A resposta de " + endereco
                + " não é a do LM Studio. Confira o endereço: ele costuma terminar em /v1.");
    }

    private static String cortar(String texto) {
        return texto.length() <= MAXIMO_DO_ERRO ? texto : texto.substring(0, MAXIMO_DO_ERRO) + "…";
    }
}
