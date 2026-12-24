package logspec.regras;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;

/** Procura {@code \0} em um JSON. O PostgreSQL não guarda esse caractere, e no log ele é trocado na leitura. */
final class CaractereNulo {

    private CaractereNulo() {
    }

    /** @return o caminho do primeiro texto ou nome de campo com o caractere */
    static Optional<String> procurar(JsonNode no) {
        return procurar(no, "");
    }

    private static Optional<String> procurar(JsonNode no, String caminho) {
        if (no.isTextual()) {
            return no.textValue().indexOf('\0') >= 0 ? Optional.of(caminho) : Optional.empty();
        }
        if (no.isArray()) {
            for (int i = 0; i < no.size(); i++) {
                Optional<String> achado = procurar(no.get(i), caminho + "[" + i + "]");
                if (achado.isPresent()) {
                    return achado;
                }
            }
        }
        for (Iterator<Map.Entry<String, JsonNode>> campos = no.fields(); campos.hasNext();) {
            Map.Entry<String, JsonNode> campo = campos.next();
            Optional<String> achado = campo.getKey().indexOf('\0') >= 0
                    ? Optional.of(caminho)
                    : procurar(campo.getValue(), caminho.isEmpty() ? campo.getKey() : caminho + "." + campo.getKey());
            if (achado.isPresent()) {
                return achado;
            }
        }
        return Optional.empty();
    }
}
