package logspec.enviador;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EstadoTest {

    private static final Marcador MARCADOR = new Marcador("9f".repeat(32), 81234, "2026-12-29T10:15:02.120");

    @TempDir
    Path pasta;

    @Test
    void gravaTrocaEApaga() throws Exception {
        Estado estado = new Estado(pasta.resolve("a.estado"));
        assertNull(estado.ler());
        estado.gravar(MARCADOR);
        assertEquals(MARCADOR, estado.ler());
        // A data volta ao servidor com os mesmos caracteres.
        assertEquals("2026-12-29T10:15:02.120", estado.ler().dataUltimaLinha());
        Marcador outro = new Marcador("ab".repeat(32), 5, "2027-01-01T00:00:00");
        estado.gravar(outro);
        assertEquals(outro, estado.ler());
        try (var arquivos = Files.list(pasta)) {
            assertEquals(1, arquivos.count());
        }
        estado.apagar();
        assertNull(estado.ler());
    }

    @Test
    void estragadoValeComoAusente() throws Exception {
        Path arquivo = pasta.resolve("a.estado");
        String inteiro = new String(Json.marcador(MARCADOR));
        for (String texto : new String[] {"", "[]", "\0\0\0", "{}", inteiro.substring(0, 60),
                inteiro.replace("2026", "x"), inteiro.replace("posicao", "p")}) {
            Files.writeString(arquivo, texto);
            assertNull(new Estado(arquivo).ler(), texto);
        }
    }

    @Test
    void umaTravaPorVez() throws Exception {
        Path estado = pasta.resolve("a.estado");
        try (Trava primeira = Trava.pegar(estado)) {
            assertNotNull(primeira);
            assertNull(Trava.pegar(estado));
            try (Trava outroLog = Trava.pegar(pasta.resolve("b.estado"))) {
                assertNotNull(outroLog);
            }
        }
        try (Trava depois = Trava.pegar(estado)) {
            assertNotNull(depois);
        }
        assertThrows(FalhaException.class, () -> Trava.pegar(pasta.resolve("nao-existe/a.estado")));
    }
}
