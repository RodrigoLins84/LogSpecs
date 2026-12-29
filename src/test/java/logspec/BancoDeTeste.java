package logspec;

import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.sql.SQLException;
import java.util.Map;
import javax.sql.DataSource;

/** Sobe um PostgreSQL 17 temporário, sem contêiner, para os testes da API. */
public class BancoDeTeste implements QuarkusTestResourceLifecycleManager {

    private EmbeddedPostgres banco;

    @Override
    public Map<String, String> start() {
        try {
            banco = EmbeddedPostgres.start();
            preparar(banco.getPostgresDatabase());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
        return Map.of(
                "quarkus.datasource.jdbc.url", banco.getJdbcUrl("postgres", "postgres"),
                "quarkus.datasource.username", "postgres",
                "quarkus.datasource.password", "postgres");
    }

    /** Antes de o aplicativo iniciar. */
    protected void preparar(DataSource vazio) throws IOException, SQLException {
    }

    @Override
    public void stop() {
        if (banco != null) {
            try {
                banco.close();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }
}
