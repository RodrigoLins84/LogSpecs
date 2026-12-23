package logspec.relatorio;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import logspec.motor.agrupamento.Fechamento;
import logspec.motor.heartbeat.FalhaHeartbeat;
import logspec.motor.resultado.ResultadoAnalise;
import logspec.motor.resultado.ResultadoAnalise.Listado;

/** Relatório compacto no formato de {@code examples/syslog-orangepi.esperado.json}. Campos nulos não aparecem. */
public class RelatorioJson {

    private final JsonMapper mapper = JsonMapper.builder()
            .serializationInclusion(JsonInclude.Include.NON_NULL)
            .addModule(new SimpleModule()
                    .addSerializer(LocalDateTime.class, texto(DateTimeFormatter.ISO_LOCAL_DATE_TIME::format))
                    .addSerializer(Fechamento.class, texto(RelatorioJson::minusculas))
                    .addSerializer(FalhaHeartbeat.Tipo.class, texto(RelatorioJson::minusculas)))
            .addMixIn(ResultadoAnalise.class, CamposDoResultado.class)
            .build();

    public String escrever(ResultadoAnalise resultado) {
        try {
            return mapper.writerWithDefaultPrettyPrinter().writeValueAsString(resultado);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Não foi possível escrever o relatório", e);
        }
    }

    private static String minusculas(Enum<?> valor) {
        return valor.name().toLowerCase(Locale.ROOT);
    }

    private static <T> JsonSerializer<T> texto(Function<T, String> conversao) {
        return new JsonSerializer<>() {
            @Override
            public void serialize(T valor, JsonGenerator saida, SerializerProvider provedor) throws IOException {
                saida.writeString(conversao.apply(valor));
            }
        };
    }

    private abstract static class CamposDoResultado {
        @JsonIgnore
        abstract List<Listado> listados();

        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        abstract Map<String, Long> cortados();
    }
}
