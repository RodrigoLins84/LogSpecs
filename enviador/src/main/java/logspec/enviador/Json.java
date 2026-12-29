package logspec.enviador;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.DateTimeException;
import java.time.LocalDateTime;

/** O que vai e volta entre o enviador e o servidor. */
final class Json {

    private static final JsonFactory FABRICA = new JsonFactory();
    private static final int FOLGA = 1024;

    private Json() {
    }

    /** Uma resposta do servidor: a de sucesso, a de conflito ou um Problem Details. */
    static final class Resposta {
        private Marcador marcador;
        private String detalhe;

        /** @return nulo se não veio */
        Marcador marcador() {
            return marcador;
        }

        /** @return nulo se não veio */
        String detalhe() {
            return detalhe;
        }
    }

    /**
     * @param anterior nulo no primeiro envio
     * @param dataReferencia só no primeiro envio
     */
    static byte[] pagina(Marcador anterior, LocalDateTime dataReferencia, String arquivo, Pagina pagina) {
        int tamanho = FOLGA;
        for (Linha linha : pagina.linhas()) {
            tamanho += linha.tamanhoNoJson();
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(tamanho);
        try (JsonGenerator json = FABRICA.createGenerator(bytes)) {
            json.writeStartObject();
            if (anterior != null) {
                json.writeFieldName("marcadorAnterior");
                escrever(json, anterior);
            }
            if (dataReferencia != null) {
                json.writeStringField("dataReferencia", dataReferencia.toString());
            }
            json.writeStringField("arquivo", arquivo);
            json.writeNumberField("posicao", pagina.posicao());
            json.writeArrayFieldStart("linhas");
            for (Linha linha : pagina.linhas()) {
                json.writeString(linha.texto());
            }
            json.writeEndArray();
            json.writeEndObject();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return bytes.toByteArray();
    }

    static byte[] marcador(Marcador marcador) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (JsonGenerator json = FABRICA.createGenerator(bytes)) {
            json.writeStartObject();
            json.writeFieldName("marcador");
            escrever(json, marcador);
            json.writeEndObject();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return bytes.toByteArray();
    }

    /** @throws IOException se não for um objeto JSON, ou se o marcador estiver incompleto */
    static Resposta ler(byte[] bytes) throws IOException {
        Resposta resposta = new Resposta();
        try (JsonParser json = FABRICA.createParser(bytes)) {
            if (json.nextToken() != JsonToken.START_OBJECT) {
                throw new IOException("Não é um objeto JSON");
            }
            while (json.nextToken() == JsonToken.FIELD_NAME) {
                String campo = json.currentName();
                JsonToken valor = json.nextToken();
                if ("marcador".equals(campo) && valor == JsonToken.START_OBJECT) {
                    resposta.marcador = lerMarcador(json);
                } else if ("detail".equals(campo) && valor == JsonToken.VALUE_STRING) {
                    resposta.detalhe = json.getText();
                } else {
                    json.skipChildren();
                }
            }
            if (json.currentToken() != JsonToken.END_OBJECT) {
                throw new IOException("JSON incompleto");
            }
        }
        return resposta;
    }

    private static void escrever(JsonGenerator json, Marcador marcador) throws IOException {
        json.writeStartObject();
        json.writeStringField("arquivo", marcador.arquivo());
        json.writeNumberField("posicao", marcador.posicao());
        json.writeStringField("dataUltimaLinha", marcador.dataUltimaLinha());
        json.writeEndObject();
    }

    private static Marcador lerMarcador(JsonParser json) throws IOException {
        String arquivo = null;
        long posicao = -1;
        String data = null;
        while (json.nextToken() == JsonToken.FIELD_NAME) {
            String campo = json.currentName();
            JsonToken valor = json.nextToken();
            if ("arquivo".equals(campo)) {
                arquivo = json.getValueAsString();
            } else if ("posicao".equals(campo) && valor == JsonToken.VALUE_NUMBER_INT) {
                posicao = json.getLongValue();
            } else if ("dataUltimaLinha".equals(campo)) {
                data = json.getValueAsString();
            } else {
                json.skipChildren();
            }
        }
        if (arquivo == null || posicao < 0 || data == null) {
            throw new IOException("Marcador incompleto");
        }
        try {
            return new Marcador(arquivo, posicao, data);
        } catch (DateTimeException e) {
            throw new IOException("Marcador com data inválida: " + data, e);
        }
    }
}
