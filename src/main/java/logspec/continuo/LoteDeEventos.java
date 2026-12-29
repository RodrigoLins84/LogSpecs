package logspec.continuo;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import logspec.motor.SaidaContinua;
import logspec.motor.leitura.Registro;
import logspec.motor.regra.Evento;

/** O que saiu do motor em um lote, para gravar de uma vez. */
final class LoteDeEventos implements SaidaContinua {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final UUID log;
    private final UUID versaoRegras;
    private final List<Fechado> eventos = new ArrayList<>();
    private final List<Long> semRegistro = new ArrayList<>();

    LoteDeEventos(UUID log, UUID versaoRegras) {
        this.log = log;
        this.versaoRegras = versaoRegras;
    }

    private record Fechado(Evento evento, List<Long> linhas) {
    }

    @Override
    public void evento(Evento evento, List<Long> linhas) {
        eventos.add(new Fechado(evento, linhas));
    }

    @Override
    public void semRegistro(long numero) {
        semRegistro.add(numero);
    }

    boolean vazio() {
        return eventos.isEmpty() && semRegistro.isEmpty();
    }

    /** Não confirma a transação. */
    void gravar(Connection conexao) throws SQLException {
        if (!eventos.isEmpty()) {
            Long[] ids = reservarIds(conexao);
            gravarEventos(conexao, ids);
            marcarLinhas(conexao, ids);
        }
        marcarSemRegistro(conexao);
    }

    private Long[] reservarIds(Connection conexao) throws SQLException {
        try (PreparedStatement consulta = conexao.prepareStatement("""
                select nextval(pg_get_serial_sequence('evento_continuo', 'id')) from generate_series(1, ?)""")) {
            consulta.setInt(1, eventos.size());
            try (ResultSet linha = consulta.executeQuery()) {
                Long[] ids = new Long[eventos.size()];
                for (int i = 0; i < ids.length; i++) {
                    linha.next();
                    ids[i] = linha.getLong(1);
                }
                return ids;
            }
        }
    }

    private void gravarEventos(Connection conexao, Long[] ids) throws SQLException {
        try (PreparedStatement insercao = conexao.prepareStatement("""
                insert into evento_continuo (id, log_id, versao_regras_id, ocorrido_em, host, processo, pid,
                  cabecalho_interno, agrupamento, regra, categoria, severidade, repeticoes, campos, mensagem)
                overriding system value
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?)""")) {
            for (int e = 0; e < ids.length; e++) {
                Evento evento = eventos.get(e).evento();
                Registro r = evento.registro();
                int i = 1;
                insercao.setLong(i++, ids[e]);
                insercao.setObject(i++, log);
                insercao.setObject(i++, versaoRegras);
                insercao.setObject(i++, r.horario());
                insercao.setString(i++, r.host());
                insercao.setString(i++, r.processo());
                insercao.setString(i++, r.pid());
                insercao.setString(i++, evento.cabecalhoInterno());
                insercao.setString(i++, evento.agrupamento());
                insercao.setString(i++, evento.regra());
                insercao.setString(i++, evento.categoria());
                insercao.setString(i++, evento.severidade().name());
                insercao.setInt(i++, r.repeticoes());
                insercao.setString(i++, JSON.writeValueAsString(evento.campos()));
                insercao.setString(i, evento.mensagem());
                insercao.addBatch();
            }
            insercao.executeBatch();
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private void marcarLinhas(Connection conexao, Long[] ids) throws SQLException {
        List<Long> numeros = new ArrayList<>();
        List<Long> doEvento = new ArrayList<>();
        List<Boolean> reconhecidas = new ArrayList<>();
        for (int e = 0; e < ids.length; e++) {
            for (Long numero : eventos.get(e).linhas()) {
                numeros.add(numero);
                doEvento.add(ids[e]);
                reconhecidas.add(eventos.get(e).evento().reconhecido());
            }
        }
        try (PreparedStatement mudanca = conexao.prepareStatement("""
                update linha_log l set evento_id = n.evento,
                  situacao = case when n.reconhecida then 'PROCESSADA' else 'SEM_REGRA' end
                from unnest(?::bigint[], ?::bigint[], ?::boolean[]) as n(numero, evento, reconhecida)
                where l.log_id = ? and l.numero = n.numero and l.situacao = 'NAO_PROCESSADA'""")) {
            mudanca.setArray(1, conexao.createArrayOf("bigint", numeros.toArray()));
            mudanca.setArray(2, conexao.createArrayOf("bigint", doEvento.toArray()));
            mudanca.setArray(3, conexao.createArrayOf("boolean", reconhecidas.toArray()));
            mudanca.setObject(4, log);
            exigir(numeros.size(), mudanca.executeUpdate());
        }
    }

    /**
     * Linhas em branco ou sem cabeçalho que chegaram depois de o evento da anterior ser fechado ficam com ele. Só no
     * começo do log não há anterior.
     */
    private void marcarSemRegistro(Connection conexao) throws SQLException {
        if (semRegistro.isEmpty()) {
            return;
        }
        try (PreparedStatement mudanca = conexao.prepareStatement("""
                update linha_log l set evento_id = a.evento_id, situacao = coalesce(a.situacao, 'SEM_REGRA')
                from (select 1) as sempre left join linha_log a on a.log_id = ? and a.numero = ?
                where l.log_id = ? and l.numero between ? and ? and l.situacao = 'NAO_PROCESSADA'""")) {
            for (int inicio = 0; inicio < semRegistro.size();) {
                int fim = inicio;
                while (fim + 1 < semRegistro.size() && semRegistro.get(fim + 1) == semRegistro.get(fim) + 1) {
                    fim++;
                }
                mudanca.setObject(1, log);
                mudanca.setLong(2, semRegistro.get(inicio) - 1);
                mudanca.setObject(3, log);
                mudanca.setLong(4, semRegistro.get(inicio));
                mudanca.setLong(5, semRegistro.get(fim));
                exigir(fim - inicio + 1, mudanca.executeUpdate());
                inicio = fim + 1;
            }
        }
    }

    private void exigir(int esperadas, int mudadas) {
        if (mudadas != esperadas) {
            throw new IllegalStateException("O log " + log + " deveria ter " + esperadas
                    + " linhas pendentes neste lote, mas só " + mudadas + " mudaram de situação");
        }
    }
}
