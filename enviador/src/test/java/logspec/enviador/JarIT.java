package logspec.enviador;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.jar.JarFile;
import org.junit.jupiter.api.Test;

class JarIT {

    private static final int VERSAO_DO_JAVA_11 = 55;

    @Test
    void semArgumentosExplicaOUso() {
        Enviador.Saida saida = Enviador.rodar();
        assertEquals(1, saida.codigo());
        assertTrue(saida.texto().startsWith("Uso: java"), saida.texto());
    }

    @Test
    void umJarSoParaJava11() throws IOException {
        try (JarFile jar = new JarFile(System.getProperty("jar.do.enviador"))) {
            assertTrue(jar.getEntry("com/fasterxml/jackson/core/JsonFactory.class") != null, "falta o Jackson");
            byte[] classe = jar.getInputStream(jar.getEntry("logspec/enviador/Principal.class")).readNBytes(8);
            assertEquals(VERSAO_DO_JAVA_11, classe[7]);
        }
    }
}
