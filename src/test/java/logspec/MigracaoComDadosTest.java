package logspec;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

/** O aplicativo inicia sobre um banco da V3, já com uma análise. */
@QuarkusTest
@WithTestResource(MigracaoComDadosTest.BancoDaV3.class)
class MigracaoComDadosTest {

    private static final String ANALISE = "00000000-0000-0000-0000-000000000003";

    @Inject
    Flyway flyway;

    @Test
    void asAnalisesContinuamAbrindo() {
        assertTrue(flyway.info().applied().length > 3, "nenhuma migração depois da V3");

        given().get("/api/analises").then().statusCode(200).body("id", contains(ANALISE));
        String endereco = "/api/analises/" + ANALISE;
        given().get(endereco).then().statusCode(200)
                .body("situacao", equalTo("CONCLUIDA"))
                .body("totais.linhas", equalTo(1))
                .body("regras.conjunto", equalTo("Orange Pi"))
                .body("relatorioDescritivo.texto", equalTo("Tudo certo"));
        given().get(endereco + "/eventos").then().statusCode(200).body("itens.mensagem", contains("teste"));
        given().get(endereco + "/relatorio?formato=texto").then().statusCode(200).body(containsString("Relatório"));
    }

    public static class BancoDaV3 extends BancoDeTeste {

        @Override
        protected void preparar(DataSource vazio) throws IOException, SQLException {
            Flyway.configure().dataSource(vazio).locations("filesystem:src/main/resources/db/migration")
                    .target("3").load().migrate();
            try (Connection conexao = vazio.getConnection()) {
                executar(conexao, "insert into conjunto_regras (id, nome) "
                        + "values ('00000000-0000-0000-0000-000000000001', 'Orange Pi')");
                executar(conexao, """
                        insert into versao_regras (id, conjunto_id, numero, regras)
                        values ('00000000-0000-0000-0000-000000000002', '00000000-0000-0000-0000-000000000001', 1,
                          ?::jsonb)""", Files.readString(Path.of("examples/orangepi.regras.json")));
                executar(conexao, """
                        insert into analise (id, versao_regras_id, situacao, data_referencia, inicio_log, fim_log,
                          concluida_em, relatorio, relatorio_texto, relatorio_descritivo,
                          relatorio_descritivo_modelo, relatorio_descritivo_em)
                        values (?::uuid, '00000000-0000-0000-0000-000000000002', 'CONCLUIDA', '2026-09-08',
                          '2026-09-08 10:00:00', '2026-09-08 10:00:00', now(),
                          '{"totais":{"linhas":1,"eventos":1,"reconhecidos":0,"naoReconhecidos":1,
                            "linhasSemCabecalho":0},"porSeveridade":{"INFO":1}}', 'Relatório', 'Tudo certo',
                          'modelo', now())""", ANALISE);
                executar(conexao, """
                        insert into evento (analise_id, arquivo_ordem, linha, ocorrido_em, host, processo, categoria,
                          severidade, mensagem, texto, linhas)
                        values (?::uuid, 0, 1, '2026-09-08 10:00:00', 'orangepi', 'app', 'NAO_RECONHECIDO', 'INFO',
                          'teste', 'teste', '{1}')""", ANALISE);
            }
        }

        private static void executar(Connection conexao, String sql, String... valores) throws SQLException {
            try (PreparedStatement comando = conexao.prepareStatement(sql)) {
                for (int i = 0; i < valores.length; i++) {
                    comando.setString(i + 1, valores[i]);
                }
                comando.executeUpdate();
            }
        }
    }
}
