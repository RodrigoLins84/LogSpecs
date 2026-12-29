package logspec.enviador;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConfiguracaoTest {

    private static final String COMPLETA = "# comentário\nservidor=http://10.8.0.1:8080/\nchave=abc\n"
            + "arquivo=/var/log/ação\nestado=/var/lib/logspec/a.estado\n";

    @TempDir
    Path pasta;

    @Test
    void lidaComoUtf8() throws Exception {
        Configuracao lida = ler(COMPLETA);
        assertEquals("http://10.8.0.1:8080", lida.servidor().toString());
        assertEquals("abc", lida.chave());
        assertEquals(Path.of("/var/log/ação"), lida.arquivo());
        assertEquals(Path.of("/var/lib/logspec/a.estado"), lida.estado());
        assertNull(lida.rotacionados());
        assertEquals(Path.of("/var/log.hdd"), ler(COMPLETA + "rotacionados=/var/log.hdd\n").rotacionados());
    }

    @Test
    void errosDizemOCampo() {
        recusada("", "servidor", "chave", "arquivo", "estado");
        recusada(COMPLETA.replace("chave=abc", "chave="), "chave");
        recusada(COMPLETA + "chavee=1\n", "chavee");
        recusada(COMPLETA.replace("/var/log/ação", "syslog"), "arquivo");
        recusada(COMPLETA + "rotacionados=\n", "rotacionados");
        recusada(COMPLETA.replace("http://10.8.0.1:8080/", "10.8.0.1:8080"), "servidor");
        recusada(COMPLETA.replace("8080/", "8080/api"), "servidor");
        String erro = recusada(COMPLETA.replace("chave=abc", "chave=segredo é"), "chave");
        assertFalse(erro.contains("segredo"), erro);
        assertTrue(assertThrows(FalhaException.class, () -> Configuracao.ler(pasta.resolve("nada"))).getMessage()
                .contains("nada"));
    }

    private Configuracao ler(String texto) throws FalhaException {
        try {
            return Configuracao.ler(Files.writeString(pasta.resolve("a.properties"), texto));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Pelo menos um dos campos precisa estar na mensagem. */
    private String recusada(String texto, String... campos) {
        String erro = assertThrows(FalhaException.class, () -> ler(texto)).getMessage();
        assertTrue(java.util.Arrays.stream(campos).anyMatch(erro::contains), erro);
        return erro;
    }
}
