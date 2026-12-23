package logspec;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;
import org.junit.jupiter.api.Test;

class EnderecoDeEscutaTest {

    // Lê o arquivo do aplicativo: em teste o Quarkus já usa "localhost", o que esconderia a falta da configuração.
    @Test
    void escutaSoNaPropriaMaquina() throws IOException {
        var propriedades = new Properties();
        try (InputStream arquivo = getClass().getResourceAsStream("/application.properties")) {
            propriedades.load(arquivo);
        }
        assertEquals("127.0.0.1", propriedades.getProperty("quarkus.http.host"));
    }
}
