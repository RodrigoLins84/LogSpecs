package logspec.assistente;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * Transforma a resposta do modelo em uma regra de {@code contracts/regras.schema.json}. Nem tudo o que sai daqui é
 * válido: quem confere é o {@link AvaliadorDeSugestao}.
 */
final class ConversorDeSugestao {

    private static final ObjectMapper JSON =
            new ObjectMapper().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private static final Pattern CERCA = Pattern.compile("^```(?:json)?\\s*(.*?)\\s*```$", Pattern.DOTALL);
    private static final Pattern ACENTOS = Pattern.compile("\\p{M}+");
    private static final Pattern FORA_DO_NOME = Pattern.compile("[^a-z0-9]+");
    private static final Set<String> SEVERIDADES = Set.of("CRITICO", "ERRO", "AVISO", "INFO", "DO_NIVEL");
    private static final Set<String> FORMATOS = Set.of("inteiro", "decimal", "palavra", "texto", "ip", "caminho",
            "duracao", "hexadecimal", "classe_java");
    private static final int MAXIMO_DO_NOME = 80;
    private static final int MAXIMO_DA_EXPLICACAO = 1_000;

    private ConversorDeSugestao() {
    }

    /**
     * @param regra pronta para abrir nos blocos, mesmo com erros
     * @param explicacao texto do modelo, sem interpretar
     * @param erros o que a conversão já viu de errado
     */
    record Convertida(ObjectNode regra, String explicacao, List<String> erros) {
    }

    /**
     * @param quando condições tiradas das linhas; vazio se não houver nenhuma
     * @param idEmUso ids de regras que já existem no conjunto
     * @return vazio se a resposta não for o JSON pedido
     */
    static Optional<Convertida> converter(String resposta, ObjectNode quando, Predicate<String> idEmUso) {
        JsonNode raiz;
        try {
            raiz = JSON.readTree(CERCA.matcher(resposta.strip()).replaceFirst("$1"));
        } catch (JsonProcessingException e) {
            return Optional.empty();
        }
        if (!raiz.path("partes").isArray()) {
            return Optional.empty();
        }
        List<String> erros = new ArrayList<>();
        String nome = cortar(raiz.path("nome").asText("").strip(), MAXIMO_DO_NOME);
        String id = primeiroNome(60, raiz.path("id").asText(""), nome);
        ObjectNode regra = JSON.createObjectNode();
        regra.put("id", livre(id.isEmpty() ? "regra_sugerida" : id, idEmUso));
        regra.put("nome", nome.isEmpty() ? "Regra sugerida" : nome);
        String categoria = primeiroNome(30, raiz.path("categoria").asText(""));
        regra.put("categoria", categoria.isEmpty() ? "APLICACAO" : categoria.toUpperCase(Locale.ROOT));
        String severidade = raiz.path("severidade").asText("");
        regra.put("severidade", SEVERIDADES.contains(severidade) ? severidade : "DO_NIVEL");
        regra.put("prioridade", "normal");
        if (!quando.isEmpty()) {
            regra.set("quando", quando);
        }
        padrao(raiz.get("partes"), regra.putArray("padrao"), erros);
        return Optional.of(new Convertida(regra,
                cortar(raiz.path("explicacao").asText("").strip(), MAXIMO_DA_EXPLICACAO), List.copyOf(erros)));
    }

    /** Cada tipo usa só os seus campos; os outros, que o schema obriga o modelo a escrever, são ignorados. */
    private static void padrao(JsonNode partes, ArrayNode padrao, List<String> erros) {
        for (int i = 0; i < partes.size(); i++) {
            JsonNode parte = partes.get(i);
            String tipo = parte.path("tipo").asText("");
            switch (tipo) {
                case "fixo" -> {
                    String texto = parte.path("texto").asText("");
                    if (!texto.isEmpty()) {
                        padrao.addObject().put("tipo", "fixo").put("texto", texto);
                    }
                }
                case "variavel" -> {
                    String nome = nome(parte.path("nome").asText(""), 40);
                    if (nome.isEmpty()) {
                        erros.add("A parte " + (i + 1) + " é uma variável sem um nome que comece por letra");
                    }
                    String formato = parte.path("formato").asText("");
                    if (!FORMATOS.contains(formato)) {
                        erros.add("A parte " + (i + 1) + " é uma variável sem um formato conhecido");
                        formato = "texto";
                    }
                    padrao.addObject().put("tipo", "variavel").put("nome", nome).put("formato", formato);
                }
                case "espaco" -> padrao.addObject().put("tipo", "espaco");
                default -> erros.add("A parte " + (i + 1) + " não é \"fixo\", \"variavel\" nem \"espaco\"");
            }
        }
    }

    private static String primeiroNome(int maximo, String... candidatos) {
        for (String candidato : candidatos) {
            String nome = nome(candidato, maximo);
            if (!nome.isEmpty()) {
                return nome;
            }
        }
        return "";
    }

    /** Minúsculas, sem acento, {@code _} no lugar do resto. Vazio se não sobrar nada que comece por letra. */
    static String nome(String texto, int maximo) {
        String semAcento = ACENTOS.matcher(Normalizer.normalize(texto, Normalizer.Form.NFD)).replaceAll("");
        String nome = FORA_DO_NOME.matcher(semAcento.toLowerCase(Locale.ROOT)).replaceAll("_")
                .replaceFirst("^[_0-9]+", "");
        return nome.substring(0, Math.min(maximo, nome.length())).replaceFirst("_+$", "");
    }

    /** O mesmo id, ou ele com um número no fim. */
    static String livre(String id, Predicate<String> emUso) {
        String livre = id;
        for (int n = 2; emUso.test(livre); n++) {
            String fim = "_" + n;
            livre = id.substring(0, Math.min(id.length(), 60 - fim.length())) + fim;
        }
        return livre;
    }

    private static String cortar(String texto, int maximo) {
        if (texto.codePointCount(0, texto.length()) <= maximo) {
            return texto;
        }
        return texto.substring(0, texto.offsetByCodePoints(0, maximo)).strip();
    }
}
