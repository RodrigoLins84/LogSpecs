package logspec.continuo;

import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.UUID;
import javax.sql.DataSource;
import logspec.erros.ErroApi;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/** Devolve um período de um log à fila, para aplicar as regras de agora a linhas antigas. */
@ApplicationScoped
public class Reprocessamento {

    private static final int LIMITE_DA_TRANSACAO_EM_SEGUNDOS = 600;

    private final DataSource banco;
    private final FilaDeLogs fila;

    Reprocessamento(DataSource banco, FilaDeLogs fila) {
        this.banco = banco;
        this.fila = fila;
    }

    /** Horário local da máquina. Os dois extremos entram. */
    public record PeriodoPedido(
            @Schema(required = true) LocalDateTime de,
            @Schema(required = true) LocalDateTime ate) {
    }

    /**
     * O período já alargado, para não partir nenhum evento.
     *
     * @param de menor horário das linhas; falta se não havia nenhuma
     * @param ate maior horário das linhas; falta se não havia nenhuma
     */
    public record PeriodoReprocessado(LocalDateTime de, LocalDateTime ate, long linhas) {
    }

    /** Linhas seguidas, pela ordem de chegada. */
    private record Trecho(long primeira, long ultima) {
    }

    PeriodoReprocessado reprocessar(UUID log, PeriodoPedido periodo) {
        if (periodo == null) {
            throw ErroApi.pedidoInvalido("Falta o corpo do pedido");
        }
        if (periodo.de() == null) {
            throw ErroApi.campoInvalido("de", "Informe o início do período");
        }
        if (periodo.ate() == null) {
            throw ErroApi.campoInvalido("ate", "Informe o fim do período");
        }
        Campos.ano("de", periodo.de());
        Campos.ano("ate", periodo.ate());
        if (periodo.ate().isBefore(periodo.de())) {
            throw ErroApi.campoInvalido("ate", "O fim do período não pode ser antes do início");
        }
        PeriodoReprocessado devolvido = QuarkusTransaction.requiringNew().timeout(LIMITE_DA_TRANSACAO_EM_SEGUNDOS)
                .call(() -> {
                    try (Connection conexao = banco.getConnection()) {
                        return devolver(conexao, log, periodo);
                    }
                });
        fila.acordar(log);
        return devolvido;
    }

    private static PeriodoReprocessado devolver(Connection conexao, UUID log, PeriodoPedido periodo) throws SQLException {
        travar(conexao, log);
        Trecho trecho = doPeriodo(conexao, log, periodo);
        if (trecho == null) {
            return new PeriodoReprocessado(null, null, 0);
        }
        Trecho alargado = alargar(conexao, log, trecho);
        while (!alargado.equals(trecho)) {
            trecho = alargado;
            alargado = alargar(conexao, log, trecho);
        }
        desfazer(conexao, log, trecho);
        return resumir(conexao, log, trecho);
    }

    /** Espera o lote que estiver sendo processado. */
    private static void travar(Connection conexao, UUID log) throws SQLException {
        try (PreparedStatement consulta = conexao.prepareStatement(
                "select 1 from log_maquina where id = ? for update")) {
            consulta.setObject(1, log);
            try (ResultSet linha = consulta.executeQuery()) {
                if (!linha.next()) {
                    throw ErroApi.naoEncontrado("Log não encontrado");
                }
            }
        }
    }

    /**
     * Da primeira à última linha com horário no período, com tudo o que chegou entre elas. Se o relógio da máquina
     * voltou, isso inclui linhas de outros horários: sem elas, um evento poderia ser partido.
     */
    private static Trecho doPeriodo(Connection conexao, UUID log, PeriodoPedido periodo) throws SQLException {
        try (PreparedStatement consulta = conexao.prepareStatement("""
                select min(numero), max(numero) from linha_log where log_id = ? and horario between ? and ?""")) {
            consulta.setObject(1, log);
            consulta.setObject(2, periodo.de());
            consulta.setObject(3, periodo.ate());
            return trecho(consulta);
        }
    }

    /** Inclui as linhas que faltam dos eventos do trecho. As novas podem ser de outros eventos: repita até não mudar. */
    private static Trecho alargar(Connection conexao, UUID log, Trecho trecho) throws SQLException {
        try (PreparedStatement consulta = conexao.prepareStatement("""
                select least(?, min(numero)), greatest(?, max(numero)) from linha_log
                where log_id = ? and evento_id in (
                  select evento_id from linha_log where log_id = ? and numero between ? and ?)""")) {
            consulta.setLong(1, trecho.primeira());
            consulta.setLong(2, trecho.ultima());
            consulta.setObject(3, log);
            consulta.setObject(4, log);
            consulta.setLong(5, trecho.primeira());
            consulta.setLong(6, trecho.ultima());
            return trecho(consulta);
        }
    }

    private static Trecho trecho(PreparedStatement consulta) throws SQLException {
        try (ResultSet linha = consulta.executeQuery()) {
            linha.next();
            long primeira = linha.getLong(1);
            return linha.wasNull() ? null : new Trecho(primeira, linha.getLong(2));
        }
    }

    /** As linhas largam os eventos no mesmo comando, para a exclusão não ter de procurá-las uma a uma. */
    private static void desfazer(Connection conexao, UUID log, Trecho trecho) throws SQLException {
        try (PreparedStatement mudanca = conexao.prepareStatement("""
                with antigos as (
                  select distinct evento_id from linha_log where log_id = ? and numero between ? and ?),
                devolvidas as (
                  update linha_log set situacao = 'NAO_PROCESSADA', evento_id = null
                  where log_id = ? and numero between ? and ? and situacao <> 'NAO_PROCESSADA')
                delete from evento_continuo where id in (select evento_id from antigos)""")) {
            mudanca.setObject(1, log);
            mudanca.setLong(2, trecho.primeira());
            mudanca.setLong(3, trecho.ultima());
            mudanca.setObject(4, log);
            mudanca.setLong(5, trecho.primeira());
            mudanca.setLong(6, trecho.ultima());
            mudanca.executeUpdate();
        }
    }

    private static PeriodoReprocessado resumir(Connection conexao, UUID log, Trecho trecho) throws SQLException {
        try (PreparedStatement consulta = conexao.prepareStatement("""
                select min(horario), max(horario), count(*) from linha_log
                where log_id = ? and numero between ? and ?""")) {
            consulta.setObject(1, log);
            consulta.setLong(2, trecho.primeira());
            consulta.setLong(3, trecho.ultima());
            try (ResultSet linha = consulta.executeQuery()) {
                linha.next();
                return new PeriodoReprocessado(linha.getObject(1, LocalDateTime.class),
                        linha.getObject(2, LocalDateTime.class), linha.getLong(3));
            }
        }
    }
}
