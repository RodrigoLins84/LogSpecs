package logspec;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.module.SimpleModule;
import io.quarkus.jackson.ObjectMapperCustomizer;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** JSON da API: nada é descartado em silêncio na entrada, e campos nulos não saem. */
@Singleton
public class ConfiguracaoJson implements ObjectMapperCustomizer {

    @Override
    public void customize(ObjectMapper mapper) {
        mapper.getFactory().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
        mapper.enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
        mapper.setSerializationInclusion(JsonInclude.Include.NON_NULL);
        // Sempre com os segundos, como no relatório: o padrão escreve 10:00 em vez de 10:00:00.
        mapper.registerModule(new SimpleModule("horarios").addSerializer(LocalDateTime.class, new Horario()));
    }

    private static final class Horario extends JsonSerializer<LocalDateTime> {
        @Override
        public void serialize(LocalDateTime valor, JsonGenerator saida, SerializerProvider provedor)
                throws IOException {
            saida.writeString(DateTimeFormatter.ISO_LOCAL_DATE_TIME.format(valor));
        }
    }
}
