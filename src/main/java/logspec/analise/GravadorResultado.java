package logspec.analise;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.sql.DataSource;
import logspec.motor.ConsumidorEventos;
import logspec.motor.heartbeat.FalhaHeartbeat;
import logspec.motor.leitura.Linha;
import logspec.motor.leitura.Registro;
import logspec.motor.rajada.RajadaEncontrada;
import logspec.motor.regra.Evento;
import logspec.motor.resultado.ResultadoAnalise;
import logspec.relatorio.RelatorioJson;
import logspec.relatorio.RelatorioTexto;

/**
 * Grava o resultado de uma análise em uma transação só: ou fica tudo, com a situação {@code CONCLUIDA}, ou nada.
 * Usa JDBC porque o Hibernate não agrupa inserções em tabelas com {@code identity}.
 */
final class GravadorResultado implements ConsumidorEventos, AutoCloseable {

    static final int EVENTOS_POR_LOTE = 1000;
    /** Um lote com linhas enormes é gravado antes, para não ocupar a memória. */
    private static final int CARACTERES_POR_LOTE = 8 * 1024 * 1024;

    private static final ObjectMapper JSON = new ObjectMapper();

    private final UUID analise;
    private final Connection conexao;
    private final PreparedStatement eventos;
    private int noLote;
    private long caracteresNoLote;

    GravadorResultado(DataSource banco, UUID analise) throws SQLException {
        this.analise = analise;
        conexao = banco.getConnection();
        try {
            conexao.setAutoCommit(false);
            eventos = conexao.prepareStatement("""
                    insert into evento (analise_id, arquivo_ordem, linha, quantidade_linhas, linhas, ocorrido_em, host,
                      processo, pid, cabecalho_interno, agrupamento, regra, categoria, severidade, repeticoes, campos,
                      mensagem, texto)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?)""");
        } catch (SQLException | RuntimeException e) {
            conexao.close();
            throw e;
        }
    }

    /** Falha de gravação dentro do motor, que não conhece {@link SQLException}. */
    static final class FalhaDeGravacao extends RuntimeException {
        private static final long serialVersionUID = 1L;

        FalhaDeGravacao(SQLException causa) {
            super(causa);
        }
    }

    @Override
    public void receber(Evento evento) {
        try {
            Registro r = evento.registro();
            Integer[] linhas = evento.linhas().stream().map(Math::toIntExact).toArray(Integer[]::new);
            String texto = texto(evento);
            int i = 1;
            eventos.setObject(i++, analise);
            eventos.setInt(i++, r.arquivo());
            eventos.setInt(i++, linhas[0]);
            eventos.setInt(i++, linhas.length);
            eventos.setArray(i++, conexao.createArrayOf("int4", linhas));
            eventos.setObject(i++, r.horario());
            eventos.setString(i++, r.host());
            eventos.setString(i++, r.processo());
            eventos.setString(i++, r.pid());
            eventos.setString(i++, evento.cabecalhoInterno());
            eventos.setString(i++, evento.agrupamento());
            eventos.setString(i++, evento.regra());
            eventos.setString(i++, evento.categoria());
            eventos.setString(i++, evento.severidade().name());
            eventos.setInt(i++, r.repeticoes());
            eventos.setString(i++, json(evento.campos()));
            eventos.setString(i++, evento.mensagem());
            eventos.setString(i, texto);
            eventos.addBatch();
            noLote++;
            caracteresNoLote += texto.length();
            if (noLote == EVENTOS_POR_LOTE || caracteresNoLote > CARACTERES_POR_LOTE) {
                gravarLote();
            }
        } catch (SQLException e) {
            throw new FalhaDeGravacao(e);
        }
    }

    /** Grava o que falta e confirma a transação. */
    void concluir(ResultadoAnalise resultado) throws SQLException {
        gravarLote();
        gravarFalhas(resultado);
        gravarRajadas(resultado);
        try (PreparedStatement fim = conexao.prepareStatement("""
                update analise set situacao = 'CONCLUIDA', concluida_em = now(), inicio_log = ?, fim_log = ?,
                  relatorio = ?::json, relatorio_texto = ?
                where id = ? and situacao = 'PROCESSANDO'""")) {
            fim.setObject(1, resultado.periodo() == null ? null : resultado.periodo().de(), Types.TIMESTAMP);
            fim.setObject(2, resultado.periodo() == null ? null : resultado.periodo().ate(), Types.TIMESTAMP);
            fim.setString(3, new RelatorioJson().escrever(resultado));
            fim.setString(4, new RelatorioTexto().escrever(resultado));
            fim.setObject(5, analise);
            if (fim.executeUpdate() != 1) {
                throw new IllegalStateException("A análise " + analise + " não está em processamento");
            }
        }
        conexao.commit();
    }

    /** Sem {@link #concluir}, desfaz tudo. */
    @Override
    public void close() throws SQLException {
        try (conexao) {
            conexao.rollback();
            eventos.close();
            conexao.setAutoCommit(true);
        }
    }

    private void gravarLote() throws SQLException {
        if (noLote > 0) {
            eventos.executeBatch();
            noLote = 0;
            caracteresNoLote = 0;
        }
    }

    private void gravarFalhas(ResultadoAnalise resultado) throws SQLException {
        try (PreparedStatement falhas = conexao.prepareStatement("""
                insert into falha_heartbeat (analise_id, heartbeat, tipo, chave, de, ate, ocorrencias_perdidas,
                  log_sem_linhas)
                values (?, ?, ?, ?::jsonb, ?, ?, ?, ?)""")) {
            for (FalhaHeartbeat falha : resultado.falhasHeartbeat()) {
                falhas.setObject(1, analise);
                falhas.setString(2, falha.heartbeat());
                falhas.setString(3, falha.tipo().name().toLowerCase(Locale.ROOT));
                falhas.setString(4, json(falha.chave()));
                falhas.setObject(5, falha.de());
                falhas.setObject(6, falha.ate());
                falhas.setLong(7, falha.ocorrenciasPerdidas());
                falhas.setBoolean(8, falha.logSemLinhas());
                falhas.addBatch();
            }
            falhas.executeBatch();
        }
    }

    private void gravarRajadas(ResultadoAnalise resultado) throws SQLException {
        try (PreparedStatement rajadas = conexao.prepareStatement("""
                insert into rajada (analise_id, rajada, host, regra, campos, quantidade, de, ate)
                values (?, ?, ?, ?, ?::jsonb, ?, ?, ?)""")) {
            for (RajadaEncontrada rajada : resultado.rajadas()) {
                rajadas.setObject(1, analise);
                rajadas.setString(2, rajada.rajada());
                rajadas.setString(3, rajada.host());
                rajadas.setString(4, rajada.regra());
                rajadas.setString(5, json(rajada.campos()));
                rajadas.setInt(6, Math.toIntExact(rajada.quantidade()));
                rajadas.setObject(7, rajada.de());
                rajadas.setObject(8, rajada.ate());
                rajadas.addBatch();
            }
            rajadas.executeBatch();
        }
    }

    /** Uma linha do log por linha, sem o cabeçalho do syslog e na ordem de {@link Evento#linhas()}. */
    private static String texto(Evento evento) {
        return Stream.concat(Stream.of(evento.registro()), evento.juntados().stream())
                .flatMap(r -> Stream.concat(Stream.of(r.corpo()), r.continuacoes().stream().map(Linha::texto)))
                .collect(Collectors.joining("\n"));
    }

    private static String json(Map<String, String> valores) {
        try {
            return JSON.writeValueAsString(valores);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
