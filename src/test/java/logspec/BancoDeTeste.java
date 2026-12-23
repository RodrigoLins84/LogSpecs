package logspec;

import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;

/** Sobe um PostgreSQL 17 temporário, sem contêiner, para os testes da API. */
public class BancoDeTeste implements QuarkusTestResourceLifecycleManager {

    private EmbeddedPostgres banco;

    @Override
    public Map<String, String> start() {
        try {
            banco = EmbeddedPostgres.start();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return Map.of(
                "quarkus.datasource.jdbc.url", banco.getJdbcUrl("postgres", "postgres"),
                "quarkus.datasource.username", "postgres",
                "quarkus.datasource.password", "postgres");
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
