package logspec.regras;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.networknt.schema.Error;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import com.networknt.schema.path.NodePath;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import logspec.motor.validacao.Problema;

/** Confere um conjunto de regras com {@code contracts/regras.schema.json}. */
public class ValidadorSchema {

    private static final String ARQUIVO = "/contracts/regras.schema.json";

    private final Schema schema = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12)
            .getSchema(elementosPorTipo(carregar()));

    public List<Problema> validar(JsonNode regras) {
        return schema.validate(regras).stream()
                .map(erro -> new Problema(caminho(erro), Problema.Codigo.SCHEMA, mensagem(erro)))
                .distinct()
                .toList();
    }

    private static ObjectNode carregar() {
        try (InputStream entrada = ValidadorSchema.class.getResourceAsStream(ARQUIVO)) {
            if (entrada == null) {
                throw new IllegalStateException("O schema não está no classpath: " + ARQUIVO);
            }
            return (ObjectNode) new ObjectMapper().readTree(entrada);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Troca o {@code oneOf} dos elementos por uma escolha pelo campo {@code tipo}. Aceita os mesmos documentos, mas um
     * erro em um elemento {@code fixo} não vem acompanhado dos erros das outras quatro opções.
     */
    private static ObjectNode elementosPorTipo(ObjectNode schema) {
        ObjectNode definicoes = (ObjectNode) schema.get("$defs");
        JsonNode opcoes = definicoes.required("elemento").required("oneOf");

        ObjectNode elemento = definicoes.putObject("elemento");
        elemento.put("type", "object").putArray("required").add("tipo");
        ArrayNode tipos = elemento.putObject("properties").putObject("tipo").putArray("enum");
        ArrayNode escolhas = elemento.putArray("allOf");
        for (JsonNode opcao : opcoes) {
            String definicao = opcao.required("$ref").asText().substring("#/$defs/".length());
            JsonNode tipo = definicoes.required(definicao).at("/properties/tipo/const");
            tipos.add(tipo);
            ObjectNode escolha = escolhas.addObject();
            ObjectNode condicao = escolha.putObject("if");
            condicao.putArray("required").add("tipo");
            condicao.putObject("properties").putObject("tipo").set("const", tipo);
            escolha.set("then", opcao);
        }
        return schema;
    }

    /** Campo ausente ou sobrando: o caminho aponta para ele, e não para o objeto que o contém. */
    private static String caminho(Error erro) {
        StringBuilder caminho = new StringBuilder();
        NodePath local = erro.getInstanceLocation();
        for (int i = 0; i < local.getNameCount(); i++) {
            if (local.getElement(i) instanceof Integer indice) {
                caminho.append('[').append(indice).append(']');
            } else {
                campo(caminho, local.getName(i));
            }
        }
        String campo = campoDoErro(erro);
        if (campo != null) {
            campo(caminho, campo);
        }
        return caminho.toString();
    }

    /** Campo que falta ou sobra, ou nulo. Em {@code dependentRequired} a biblioteca o traz no primeiro argumento. */
    private static String campoDoErro(Error erro) {
        return erro.getKeyword().equals("dependentRequired")
                ? String.valueOf(erro.getArguments()[0])
                : erro.getProperty();
    }

    private static void campo(StringBuilder caminho, String nome) {
        caminho.append(caminho.isEmpty() ? "" : ".").append(nome);
    }

    private static String mensagem(Error erro) {
        JsonNode limite = erro.getSchemaNode();
        return switch (erro.getKeyword()) {
            case "required", "dependentRequired" -> "O campo \"" + campoDoErro(erro) + "\" é obrigatório";
            case "additionalProperties" -> "O campo \"" + erro.getProperty() + "\" não existe no formato";
            case "type" -> "O valor precisa ser " + tipo(limite.asText());
            case "const" -> "O valor precisa ser " + limite;
            case "enum" -> "Valor desconhecido. Use um destes: " + valores(limite);
            case "pattern" -> "O valor não segue o formato " + limite.asText();
            case "minLength" -> "O texto precisa ter ao menos " + limite + " caractere(s)";
            case "maxLength" -> "O texto pode ter no máximo " + limite + " caracteres";
            case "minItems" -> "A lista precisa ter ao menos " + limite + " item(ns)";
            case "maxItems" -> "A lista pode ter no máximo " + limite + " itens";
            case "uniqueItems" -> "A lista não pode ter itens repetidos";
            case "minProperties" -> "Informe ao menos " + limite + " campo(s)";
            case "minimum" -> "O valor mínimo é " + limite;
            case "maximum" -> "O valor máximo é " + limite;
            case "exclusiveMinimum" -> "O valor precisa ser maior que " + limite;
            case "not" -> "Nesta combinação não é permitido usar: " + camposProibidos(limite, erro.getInstanceNode());
            default -> "O valor não segue o formato das regras (" + erro.getKeyword() + ")";
        };
    }

    private static String tipo(String tipo) {
        return switch (tipo) {
            case "object" -> "um objeto";
            case "array" -> "uma lista";
            case "string" -> "um texto";
            case "integer" -> "um número inteiro";
            case "number" -> "um número";
            case "boolean" -> "true ou false";
            default -> tipo;
        };
    }

    private static String valores(JsonNode lista) {
        List<String> valores = new ArrayList<>();
        lista.forEach(valor -> valores.add(valor.asText()));
        return String.join(", ", valores);
    }

    private static String camposProibidos(JsonNode proibido, JsonNode valor) {
        List<String> campos = new ArrayList<>();
        proibido.findValues("required").forEach(lista -> lista.forEach(campo -> {
            if (valor.has(campo.asText())) {
                campos.add(campo.asText());
            }
        }));
        return String.join(", ", campos);
    }
}
