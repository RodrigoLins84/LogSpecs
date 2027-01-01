package logspec.continuo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import logspec.motor.modelo.Severidade;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

/**
 * 5 milhões de linhas em um log, em um banco só deste teste. Com poucas linhas, um plano ruim do PostgreSQL passaria
 * despercebido. Leva cerca de 1 minuto e usa 1,6 GB de disco, em {@code target/}.
 */
class PainelComMuitasLinhasTest {

    private static final int LINHAS = 5_000_000;
    private static final UUID LOG = UUID.fromString("00000000-0000-0000-0000-000000000003");
    private static final Duration LIMITE = Duration.ofSeconds(1);

    @Test
    void abrirUmDiaLevaMenosDe1Segundo() throws Exception {
        Path pasta = Files.createTempDirectory(Files.createDirectories(Path.of("target")), "muitas-linhas");
        try (EmbeddedPostgres postgres = EmbeddedPostgres.builder().setDataDirectory(pasta.resolve("banco"))
                .setCleanDataDirectory(true).start()) {
            DataSource banco = postgres.getPostgresDatabase();
            encher(banco);
            PainelDeLogs painel = new PainelDeLogs(banco, new ObjectMapper());
            EventosDoLog eventos = new EventosDoLog(banco, new ObjectMapper());

            // No começo, no meio e no fim: a posição do dia no log muda o plano.
            for (String dia : List.of("2026-10-02", "2026-11-15", "2026-11-28")) {
                PainelDeLogs.Periodo periodo = new PainelDeLogs.Periodo(LocalDateTime.parse(dia + "T00:00:00"),
                        LocalDateTime.parse(dia + "T23:59:59.999999"));
                long inicio = System.nanoTime();
                painel.periodo(LOG);
                PainelDeLogs.ContagemDeLinhas contagem = painel.contar(LOG, periodo);
                PainelDeLogs.PaginaDeLinhas pagina = painel.linhas(LOG, periodo, List.of(), List.of(), null, 0, 200);
                Duration tempo = Duration.ofNanos(System.nanoTime() - inicio);

                assertEquals(200, pagina.itens().size());
                assertTrue(contagem.total() > 80_000, () -> "só " + contagem.total() + " linhas em " + dia);
                assertEquals(contagem.total(), pagina.total());
                assertEquals(contagem.total(),
                        contagem.naoProcessadas() + contagem.processadas() + contagem.semRegra());
                assertTrue(tempo.compareTo(LIMITE) < 0, () -> dia + " levou " + tempo);

                inicio = System.nanoTime();
                var porSeveridade = painel.linhas(LOG, periodo, List.of(), List.of(Severidade.INFO), null, 0, 200);
                var severidades = painel.contarPorSeveridade(LOG, periodo);
                Duration doFiltro = Duration.ofNanos(System.nanoTime() - inicio);
                assertEquals(contagem.semRegra(), porSeveridade.total());
                assertEquals(contagem.semRegra(), severidades.info());
                assertEquals(contagem.total(), severidades.info() + severidades.semSeveridade());
                assertTrue(doFiltro.compareTo(LIMITE) < 0, () -> "por severidade, " + dia + " levou " + doFiltro);

                inicio = System.nanoTime();
                var semRegra = eventos.semRegra(LOG, periodo, 0, 50);
                var vizinhos = eventos.vizinhos(LOG, semRegra.itens().getFirst().exemploId());
                Duration doEditor = Duration.ofNanos(System.nanoTime() - inicio);
                assertEquals(1, semRegra.total());
                assertEquals(contagem.semRegra(), semRegra.itens().getFirst().eventos());
                assertEquals(110, vizinhos.size());
                assertTrue(doEditor.compareTo(LIMITE) < 0, () -> "sem regra, " + dia + " levou " + doEditor);
            }
        }
        // O banco apaga só a própria pasta.
        Files.delete(pasta);
    }

    private static void encher(DataSource banco) throws Exception {
        Flyway.configure().dataSource(banco).locations("filesystem:src/main/resources/db/migration").load().migrate();
        try (Connection conexao = banco.getConnection(); Statement comando = conexao.createStatement()) {
            comando.execute("""
                    insert into conjunto_regras (id, nome) values ('00000000-0000-0000-0000-000000000001', 'c');
                    insert into tipo_log (id, nome, conjunto_id) values
                      ('00000000-0000-0000-0000-000000000002', 't', '00000000-0000-0000-0000-000000000001');
                    insert into log_maquina (id, maquina, nome, caminho, tipo_id, chave_sha256) values
                      ('00000000-0000-0000-0000-000000000003', 'm', 'n', '/v',
                       '00000000-0000-0000-0000-000000000002', 'x')""");
            // Uma por 1,0368 s: 60 dias, com cerca de 83 mil por dia.
            comando.execute("""
                    insert into linha_log (log_id, numero, horario, texto, situacao)
                    select '00000000-0000-0000-0000-000000000003', n, timestamp '2026-10-01' + n * interval '1.0368 s',
                      'Oct  1 00:00:00 orangepipcplus app[' || n || ']: mensagem do tamanho comum em um syslog, '
                        || md5(n::text),
                      case when n %% 10 = 0 then 'SEM_REGRA' else 'PROCESSADA' end
                    from generate_series(1, %d) n""".formatted(LINHAS));
            // Só as linhas sem regra ganham evento: são as que o editor de regras procura.
            comando.execute("""
                    insert into versao_regras (id, conjunto_id, numero, regras) values
                      ('00000000-0000-0000-0000-000000000004', '00000000-0000-0000-0000-000000000001', 1, '{}');
                    insert into evento_continuo (id, log_id, versao_regras_id, ocorrido_em, host, processo, categoria,
                      severidade, mensagem) overriding system value
                    select numero, log_id, '00000000-0000-0000-0000-000000000004', horario, 'orangepipcplus', 'app',
                      'NAO_RECONHECIDO', 'INFO', 'mensagem ' || numero || ' do tamanho comum em um syslog'
                    from linha_log where situacao = 'SEM_REGRA';
                    update linha_log set evento_id = numero where situacao = 'SEM_REGRA'""");
            comando.execute("vacuum analyze linha_log, evento_continuo");
        }
    }
}
