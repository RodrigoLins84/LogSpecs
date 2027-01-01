package logspec.continuo;

import jakarta.enterprise.context.ApplicationScoped;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import java.util.zip.GZIPOutputStream;
import javax.sql.DataSource;
import logspec.analise.Analises;
import logspec.erros.ErroApi;
import logspec.regras.ConjuntosDeRegras;

/** Cria uma análise comum com as linhas de um período: dela saem os heartbeats, as rajadas e o relatório. */
@ApplicationScoped
public class AnaliseDoPeriodo {

    private static final int LINHAS_POR_BUSCA = 2_000;
    private static final DateTimeFormatter NO_NOME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final DataSource banco;
    private final LogsDeMaquina logs;
    private final EventosDoLog eventos;
    private final ConjuntosDeRegras conjuntos;
    private final Analises analises;

    AnaliseDoPeriodo(DataSource banco, LogsDeMaquina logs, EventosDoLog eventos, ConjuntosDeRegras conjuntos,
            Analises analises) {
        this.banco = banco;
        this.logs = logs;
        this.eventos = eventos;
        this.conjuntos = conjuntos;
        this.analises = analises;
    }

    /** As linhas são copiadas para um arquivo: a análise não muda se o log mudar. Vale a versão mais nova das regras. */
    Analises.Analise criar(UUID log, PainelDeLogs.Periodo periodo) throws IOException {
        String nome = logs.obter(log).nome() + ", " + NO_NOME.format(periodo.de()) + " a "
                + NO_NOME.format(periodo.ate()) + ".gz";
        UUID versao = conjuntos.versoes(eventos.conjunto(log)).getFirst().id();
        Path arquivo = Files.createTempFile("logspec-periodo", ".gz");
        try {
            LocalDate ultima = copiar(log, periodo, arquivo);
            return analises.obter(analises.enviar(List.of(new Analises.Enviado(nome, arquivo)), versao, ultima));
        } finally {
            // Se a análise foi criada, o arquivo já está no armazém.
            Files.deleteIfExists(arquivo);
        }
    }

    /** @return o último dia que tem linhas, de que saem os anos das linhas sem ano */
    private LocalDate copiar(UUID log, PainelDeLogs.Periodo periodo, Path arquivo) throws IOException {
        try (Connection conexao = banco.getConnection()) {
            // O driver só busca em partes dentro de uma transação.
            conexao.setAutoCommit(false);
            try {
                return copiar(conexao, log, periodo, arquivo);
            } finally {
                conexao.rollback();
                conexao.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Falha ao copiar as linhas do log", e);
        }
    }

    private static LocalDate copiar(Connection conexao, UUID log, PainelDeLogs.Periodo periodo, Path arquivo)
            throws SQLException, IOException {
        long primeira;
        long ultima;
        LocalDate dia;
        try (PreparedStatement limites = conexao.prepareStatement(
                "select min(numero), max(numero), max(horario) from linha_log"
                        + " where log_id = ? and horario between ? and ?")) {
            preencher(limites, log, periodo.de(), periodo.ate());
            try (ResultSet l = limites.executeQuery()) {
                l.next();
                primeira = l.getLong(1);
                if (l.wasNull()) {
                    throw ErroApi.semResposta("Não há linhas neste período");
                }
                ultima = l.getLong(2);
                // O maior, e não o da última a chegar: o relógio da máquina pode ter voltado.
                dia = l.getObject(3, LocalDateTime.class).toLocalDate();
            }
        }
        // Com os números, o PostgreSQL não percorre o log desde o começo para dar a ordem de chegada.
        try (PreparedStatement consulta = conexao.prepareStatement("""
                select texto from linha_log
                where log_id = ? and numero between ? and ? and horario between ? and ? order by numero""");
                Writer saida = new BufferedWriter(new OutputStreamWriter(
                        new GZIPOutputStream(Files.newOutputStream(arquivo)), StandardCharsets.UTF_8))) {
            preencher(consulta, log, primeira, ultima, periodo.de(), periodo.ate());
            consulta.setFetchSize(LINHAS_POR_BUSCA);
            try (ResultSet l = consulta.executeQuery()) {
                while (l.next()) {
                    saida.append(l.getString(1)).append('\n');
                }
            }
            return dia;
        }
    }

    private static void preencher(PreparedStatement comando, Object... valores) throws SQLException {
        for (int i = 0; i < valores.length; i++) {
            comando.setObject(i + 1, valores[i]);
        }
    }
}
