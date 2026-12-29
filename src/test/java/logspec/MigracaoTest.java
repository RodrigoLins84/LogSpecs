package logspec;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.Set;
import java.util.TreeSet;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;

@QuarkusTest
@WithTestResource(BancoDeTeste.class)
class MigracaoTest {

    @Inject
    DataSource banco;

    @Test
    void criaAsTabelasDoContrato() throws SQLException {
        var tabelas = new TreeSet<String>();
        try (var conexao = banco.getConnection();
                var consulta = conexao.createStatement();
                var linhas = consulta.executeQuery(
                        "select table_name from information_schema.tables "
                                + "where table_schema = 'public' and table_name <> 'flyway_schema_history'")) {
            while (linhas.next()) {
                tabelas.add(linhas.getString(1));
            }
        }
        assertEquals(
                Set.of("conjunto_regras", "versao_regras", "analise", "arquivo_log",
                        "evento", "falha_heartbeat", "rajada", "configuracao", "tipo_log", "log_maquina",
                        "evento_continuo", "linha_log"),
                tabelas);
    }

    @Test
    void migracaoInicialEhIgualAoContrato() throws Exception {
        assertEquals(
                Files.readString(Path.of("contracts/banco.sql")),
                Files.readString(Path.of("src/main/resources/db/migration/V1__inicial.sql")));
    }
}
