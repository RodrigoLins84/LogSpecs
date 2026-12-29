package logspec.continuo;

import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import javax.sql.DataSource;
import logspec.motor.AnalisadorContinuo;
import logspec.motor.ConjuntoRegrasCompilado;
import logspec.motor.leitura.LinhaDatada;
import logspec.regras.ValidacaoRegras;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * Aplica as regras às linhas pendentes de um log. Os eventos e a situação das linhas mudam na mesma transação, e nada
 * fica em memória de um lote para o outro: um grupo aberto continua pendente e é relido.
 */
@ApplicationScoped
public class Processador {

    /** A partir daqui, o lote é gravado assim que algum evento tiver saído. */
    private static final int LINHAS_POR_LOTE = 5000;
    private static final long CARACTERES_POR_LOTE = 8L * 1024 * 1024;
    /** Linhas trazidas do banco por vez. Uma linha pode ter 1 MB. */
    private static final int LINHAS_POR_BUSCA = 200;
    private static final int LIMITE_DA_TRANSACAO_EM_SEGUNDOS = 600;

    private final DataSource banco;
    private final Duration fecharDepoisDe;
    private final ValidacaoRegras validacao = new ValidacaoRegras();
    /** As últimas usadas. Uma versão nunca muda, então basta comparar o id. */
    private volatile Regras emUso;

    Processador(DataSource banco, @ConfigProperty(name = "logspec.continuo.fechar-depois-de") Duration fecharDepoisDe) {
        this.banco = banco;
        this.fecharDepoisDe = fecharDepoisDe;
    }

    private record Regras(UUID versao, ConjuntoRegrasCompilado compiladas) {
    }

    /** @param parado faz tempo que não chega nada, então os grupos abertos podem ser fechados */
    private record LogTravado(UUID conjunto, boolean parado) {
    }

    private enum Fim {
        /** Acabaram as linhas. */
        DO_LOG,
        /** Acabou um período a reprocessar: o que vem depois já foi processado. */
        DO_PERIODO,
        /** Há mais linhas, que ficam para o próximo lote. */
        DO_LOTE
    }

    /** Desfaz o lote, que é refeito no próximo início. */
    static final class AplicativoParando extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    List<UUID> comPendentes() {
        try (Connection conexao = banco.getConnection();
                PreparedStatement consulta = conexao.prepareStatement("""
                        select id from log_maquina l where exists (
                          select 1 from linha_log where log_id = l.id and situacao = 'NAO_PROCESSADA')
                        order by ultimo_recebimento""");
                ResultSet linhas = consulta.executeQuery()) {
            List<UUID> logs = new ArrayList<>();
            while (linhas.next()) {
                logs.add(linhas.getObject(1, UUID.class));
            }
            return logs;
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * @param parando consultado a cada linha; se o aplicativo estiver parando, o lote é desfeito
     * @return verdadeiro se ainda há o que processar agora
     */
    boolean processarLote(UUID log, BooleanSupplier parando) {
        return QuarkusTransaction.requiringNew().timeout(LIMITE_DA_TRANSACAO_EM_SEGUNDOS).call(() -> {
            try (Connection conexao = banco.getConnection()) {
                return processar(conexao, log, parando);
            }
        });
    }

    private boolean processar(Connection conexao, UUID log, BooleanSupplier parando) throws SQLException {
        LogTravado travado = travar(conexao, log);
        Long primeira = travado == null ? null : primeiraPendente(conexao, log);
        if (primeira == null) {
            return false;
        }
        Regras regras = regras(conexao, travado.conjunto());
        LoteDeEventos lote = new LoteDeEventos(log, regras.versao());
        AnalisadorContinuo analisador = new AnalisadorContinuo(regras.compiladas(), lote);
        Fim fim = ler(conexao, log, primeira, analisador, lote, parando);
        if (fim == Fim.DO_PERIODO || fim == Fim.DO_LOG && travado.parado()) {
            analisador.concluir();
        }
        lote.gravar(conexao);
        return fim != Fim.DO_LOG;
    }

    /** A trava impede que o log receba linhas, seja reprocessado ou excluído no meio do lote. Nulo se não existe mais. */
    private LogTravado travar(Connection conexao, UUID log) throws SQLException {
        try (PreparedStatement consulta = conexao.prepareStatement("""
                select t.conjunto_id, l.ultimo_recebimento <= now() - make_interval(secs => ?)
                from log_maquina l join tipo_log t on t.id = l.tipo_id where l.id = ? for update of l""")) {
            consulta.setDouble(1, fecharDepoisDe.toMillis() / 1000.0);
            consulta.setObject(2, log);
            try (ResultSet linha = consulta.executeQuery()) {
                return linha.next() ? new LogTravado(linha.getObject(1, UUID.class), linha.getBoolean(2)) : null;
            }
        }
    }

    private static Long primeiraPendente(Connection conexao, UUID log) throws SQLException {
        try (PreparedStatement consulta = conexao.prepareStatement("""
                select numero from linha_log where log_id = ? and situacao = 'NAO_PROCESSADA'
                order by numero limit 1""")) {
            consulta.setObject(1, log);
            try (ResultSet linha = consulta.executeQuery()) {
                return linha.next() ? linha.getLong(1) : null;
            }
        }
    }

    /** A versão mais nova do conjunto. */
    private Regras regras(Connection conexao, UUID conjunto) throws SQLException {
        try (PreparedStatement consulta = conexao.prepareStatement(
                "select id, regras from versao_regras where conjunto_id = ? order by numero desc limit 1")) {
            consulta.setObject(1, conjunto);
            try (ResultSet linha = consulta.executeQuery()) {
                if (!linha.next()) {
                    throw new IllegalStateException("O conjunto de regras " + conjunto + " não tem nenhuma versão");
                }
                UUID versao = linha.getObject(1, UUID.class);
                Regras atuais = emUso;
                if (atuais == null || !atuais.versao().equals(versao)) {
                    atuais = new Regras(versao, validacao.compilar(linha.getString(2)));
                    emUso = atuais;
                }
                return atuais;
            }
        }
    }

    /**
     * Lê da primeira pendente em diante. Entre as já processadas, as de eventos que começaram antes dela só marcam o
     * tempo. Se o evento começou depois, é porque a pendente é de um período a reprocessar, que acaba ali.
     */
    private static Fim ler(Connection conexao, UUID log, long primeira, AnalisadorContinuo analisador,
            LoteDeEventos lote, BooleanSupplier parando) throws SQLException {
        try (PreparedStatement consulta = conexao.prepareStatement("""
                select l.numero, l.horario, l.texto, l.situacao <> 'NAO_PROCESSADA',
                  l.situacao <> 'NAO_PROCESSADA' and not exists (
                    select 1 from linha_log a
                    where a.evento_id = l.evento_id and a.log_id = l.log_id and a.numero < ?)
                from linha_log l where l.log_id = ? and l.numero >= ? order by l.numero""")) {
            consulta.setFetchSize(LINHAS_POR_BUSCA);
            consulta.setLong(1, primeira);
            consulta.setObject(2, log);
            consulta.setLong(3, primeira);
            int lidas = 0;
            long caracteres = 0;
            try (ResultSet linha = consulta.executeQuery()) {
                while (linha.next()) {
                    if (parando.getAsBoolean()) {
                        throw new AplicativoParando();
                    }
                    if (linha.getBoolean(5)) {
                        return Fim.DO_PERIODO;
                    }
                    if ((lidas >= LINHAS_POR_LOTE || caracteres >= CARACTERES_POR_LOTE) && !lote.vazio()) {
                        return Fim.DO_LOTE;
                    }
                    String texto = linha.getString(3);
                    analisador.receber(new LinhaDatada(
                            linha.getLong(1), linha.getObject(2, LocalDateTime.class), texto, linha.getBoolean(4)));
                    lidas++;
                    caracteres += texto.length();
                }
            }
            return Fim.DO_LOG;
        }
    }
}
