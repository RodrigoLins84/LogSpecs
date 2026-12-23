package logspec.motor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.spi.ToolProvider;
import org.junit.jupiter.api.Test;

/** Lê as dependências das classes compiladas com o jdeps, então pega também nomes completos usados sem import. */
class IsolamentoDoMotorTest {

    private static final List<String> PERMITIDOS = List.of("java.", "com.google.re2j.", "logspec.motor.");

    @Test
    void motorSoDependeDoJdkEDoRe2j() {
        Set<String> dependencias = dependenciasDe(Path.of("target/classes/logspec/motor"));

        assertFalse(dependencias.isEmpty(), "o jdeps não encontrou classes do motor");
        assertEquals(Set.of(), proibidas(dependencias));
    }

    @Test
    void verificacaoPegaDependenciaProibida() {
        Set<String> dependencias = dependenciasDe(Path.of("target/test-classes/logspec/SaudeTest.class"));

        assertTrue(proibidas(dependencias).stream().anyMatch(d -> d.startsWith("io.quarkus.")), dependencias::toString);
    }

    private static Set<String> proibidas(Set<String> dependencias) {
        Set<String> proibidas = new TreeSet<>(dependencias);
        proibidas.removeIf(d -> PERMITIDOS.stream().anyMatch(d::startsWith));
        return proibidas;
    }

    private static Set<String> dependenciasDe(Path classes) {
        ToolProvider jdeps = ToolProvider.findFirst("jdeps").orElseThrow();
        StringWriter saida = new StringWriter();
        PrintWriter escritor = new PrintWriter(saida, true);
        int codigo = jdeps.run(escritor, escritor, "-verbose:class", "-filter:none", classes.toString());
        assertEquals(0, codigo, saida::toString);

        Set<String> dependencias = new TreeSet<>();
        for (String linha : saida.toString().split("\\R")) {
            int seta = linha.indexOf("-> ");
            // Linhas sem recuo resumem os módulos; as com recuo têm "classe -> dependência  origem".
            if (seta >= 0 && linha.startsWith(" ")) {
                dependencias.add(linha.substring(seta + 3).trim().split("\\s+")[0]);
            }
        }
        return dependencias;
    }
}
