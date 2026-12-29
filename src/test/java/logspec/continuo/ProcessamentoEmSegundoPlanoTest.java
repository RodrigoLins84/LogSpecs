package logspec.continuo;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Supplier;
import javax.sql.DataSource;
import logspec.BancoDeTeste;
import org.junit.jupiter.api.Test;

/** Ninguém chama o processador: as páginas o acordam, e a verificação periódica cuida do resto. */
@QuarkusTest
@WithTestResource(BancoDeTeste.class)
@TestProfile(ProcessamentoEmSegundoPlanoTest.Ligado.class)
class ProcessamentoEmSegundoPlanoTest {

    @Inject
    DataSource banco;

    public static class Ligado implements QuarkusTestProfile {

        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("logspec.continuo.em-segundo-plano", "true", "logspec.continuo.verificar-a-cada", "200ms",
                    "logspec.continuo.fechar-depois-de", "5s");
        }
    }

    @Test
    void processaEnquantoAsPaginasChegam() throws IOException {
        List<String> linhas = Files.readAllLines(ProcessadorTest.EXEMPLO);
        LogDeTeste um = new LogDeTeste(banco);
        LogDeTeste outro = new LogDeTeste(banco);
        for (int i = 0; i < linhas.size(); i += 11) {
            List<String> pagina = linhas.subList(i, Math.min(i + 11, linhas.size()));
            um.enviar(pagina);
            outro.enviar(pagina);
        }
        esperar("0", () -> pendentes(um));
        esperar("0", () -> pendentes(outro));

        um.conferir(linhas);
        outro.conferir(linhas);
    }

    @Test
    void umLogComErroNaoImpedeOsOutrosEVoltaSozinho() {
        LogDeTeste ruim = new LogDeTeste(banco);
        String versao = " from log_maquina l join tipo_log t on t.id = l.tipo_id "
                + "where v.conjunto_id = t.conjunto_id and l.id = ?";
        ruim.executar("update versao_regras v set regras = regras - 'regras'" + versao);
        ruim.enviar(ProcessadorTest.em(0, "CRON[1]: a"));
        LogDeTeste bom = new LogDeTeste(banco);
        bom.enviar(ProcessadorTest.em(0, "CRON[1]: a"));

        esperar("0", () -> pendentes(bom));
        assertEquals("1", pendentes(ruim));
        ruim.executar("update versao_regras v set regras = '" + ruim.regras.toString().replace("'", "''").replace("?", "??")
                + "'::jsonb" + versao);
        esperar("0", () -> pendentes(ruim));
    }

    private static String pendentes(LogDeTeste log) {
        return log.consultar("select count(*) from linha_log where log_id = ? and situacao = 'NAO_PROCESSADA'")
                .getFirst();
    }

    private static void esperar(String esperado, Supplier<String> atual) {
        long limite = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (!esperado.equals(atual.get()) && System.nanoTime() < limite) {
            LockSupport.parkNanos(Duration.ofMillis(50).toNanos());
        }
        assertEquals(esperado, atual.get());
    }
}
