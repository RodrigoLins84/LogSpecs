package logspec.regras;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.deser.std.StdScalarDeserializer;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;
import java.io.IOException;
import java.util.Locale;
import logspec.motor.modelo.Agrupamento;
import logspec.motor.modelo.Casar;
import logspec.motor.modelo.ConjuntoRegras;
import logspec.motor.modelo.Elemento;
import logspec.motor.modelo.Formato;
import logspec.motor.modelo.Regra;

/**
 * Lê o JSON de regras. A configuração do Jackson fica aqui, por mixins, para o motor não depender dele.
 * Só confere a forma: campos obrigatórios e limites são da validação pelo schema.
 */
public class LeitorRegras {

    /** Cada {@code opcional} usa dois níveis. Sem limite, um JSON muito aninhado estoura a pilha na validação. */
    private static final int PROFUNDIDADE_MAXIMA = 100;

    private final JsonMapper mapper = criarMapper();

    public ConjuntoRegras ler(String json) {
        try {
            ConjuntoRegras conjunto = mapper.readValue(json, ConjuntoRegras.class);
            if (conjunto == null) {
                throw new RegrasIlegiveisException("", "O conjunto de regras está vazio", null);
            }
            return conjunto;
        } catch (JsonMappingException e) {
            throw new RegrasIlegiveisException(caminho(e), "Valor inválido no JSON de regras: " + e.getOriginalMessage(), e);
        } catch (JsonProcessingException e) {
            throw new RegrasIlegiveisException("", "JSON malformado: " + e.getOriginalMessage(), e);
        }
    }

    /** O documento sem interpretar, para a validação pelo schema. Recusa JSON malformado e campos repetidos. */
    JsonNode lerArvore(String json) {
        try {
            JsonNode arvore = mapper.readTree(json);
            if (arvore.isMissingNode()) {
                throw new RegrasIlegiveisException("", "O conjunto de regras está vazio", null);
            }
            return arvore;
        } catch (JsonProcessingException e) {
            throw new RegrasIlegiveisException("", "JSON malformado: " + e.getOriginalMessage(), e);
        }
    }

    private static String caminho(JsonMappingException erro) {
        StringBuilder caminho = new StringBuilder();
        for (JsonMappingException.Reference parte : erro.getPath()) {
            if (parte.getFieldName() == null) {
                caminho.append('[').append(parte.getIndex()).append(']');
            } else {
                caminho.append(caminho.isEmpty() ? "" : ".").append(parte.getFieldName());
            }
        }
        return caminho.toString();
    }

    private static JsonMapper criarMapper() {
        SimpleModule modulo = new SimpleModule()
                .setMixInAnnotation(Elemento.class, ElementoMixin.class);
        emMinusculas(modulo, Formato.class);
        emMinusculas(modulo, Casar.class);
        emMinusculas(modulo, Agrupamento.Modo.class);
        emMinusculas(modulo, Regra.Prioridade.class);
        emMinusculas(modulo, Regra.Relatorio.Acao.class);
        JsonFactory fabrica = JsonFactory.builder()
                .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(PROFUNDIDADE_MAXIMA).build())
                .build();
        return JsonMapper.builder(fabrica)
                .addModule(modulo)
                .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .enable(DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
                .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
                .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
                .build();
    }

    private static <E extends Enum<E>> void emMinusculas(SimpleModule modulo, Class<E> tipo) {
        modulo.addDeserializer(tipo, new EnumEmMinusculas<>(tipo));
    }

    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "tipo")
    @JsonSubTypes({
        @JsonSubTypes.Type(value = Elemento.Fixo.class, name = "fixo"),
        @JsonSubTypes.Type(value = Elemento.Variavel.class, name = "variavel"),
        @JsonSubTypes.Type(value = Elemento.UmDe.class, name = "um_de"),
        @JsonSubTypes.Type(value = Elemento.Espaco.class, name = "espaco"),
        @JsonSubTypes.Type(value = Elemento.Opcional.class, name = "opcional")
    })
    private interface ElementoMixin {
    }

    /** O JSON usa {@code um_de}, {@code alta}; o Java usa {@code UM_DE}, {@code ALTA}. */
    private static final class EnumEmMinusculas<E extends Enum<E>> extends StdScalarDeserializer<E> {

        private static final long serialVersionUID = 1L;

        private final transient E[] constantes;

        EnumEmMinusculas(Class<E> tipo) {
            super(tipo);
            constantes = tipo.getEnumConstants();
        }

        @Override
        @SuppressWarnings("unchecked")
        public E deserialize(JsonParser parser, DeserializationContext contexto) throws IOException {
            String valor = parser.getValueAsString();
            for (E constante : constantes) {
                if (constante.name().toLowerCase(Locale.ROOT).equals(valor)) {
                    return constante;
                }
            }
            return (E) contexto.handleWeirdStringValue(handledType(), valor, "valor desconhecido");
        }
    }
}
