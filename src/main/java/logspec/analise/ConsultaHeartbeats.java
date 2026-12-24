package logspec.analise;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.sql.DataSource;
import logspec.erros.ErroApi;
import logspec.motor.heartbeat.SugestaoIntervalo;
import logspec.motor.heartbeat.VigiaHeartbeats;
import logspec.motor.modelo.Heartbeat;
import logspec.motor.modelo.Severidade;
import logspec.regras.LeitorRegras;

/** Séries e falhas dos heartbeats de uma análise, e o intervalo sugerido para um heartbeat novo. */
@ApplicationScoped
public class ConsultaHeartbeats {

    /** Os campos pedidos que existem no evento, em JSON. */
    private static final String CHAVE = """
            (select coalesce(jsonb_object_agg(c, campos->c), '{}') from unnest(?) c where jsonb_exists(campos, c))""";
    private static final int LINHAS_POR_VEZ = 10_000;

    private final DataSource banco;
    private final ObjectMapper json;
    private final LeitorRegras leitor = new LeitorRegras();

    ConsultaHeartbeats(DataSource banco, ObjectMapper json) {
        this.banco = banco;
        this.json = json;
    }

    /** @param falhasCortadas falhas além do limite do relatório, que não foram guardadas */
    public record LinhaDoTempo(LocalDateTime inicioLog, LocalDateTime fimLog, List<HeartbeatObservado> heartbeats,
            long falhasCortadas) {
    }

    /** @param falhas cada uma com a chave da série; vazia em {@code nunca_ocorreu} */
    public record HeartbeatObservado(String id, String nome, String regra, Severidade severidade,
            double intervaloSegundos, double toleranciaSegundos, List<Serie> series, List<Falha> falhas) {
    }

    public record Serie(Map<String, String> chave, long ocorrencias, LocalDateTime primeira, LocalDateTime ultima) {
    }

    /**
     * @param tipo {@code interrupcao}, {@code atraso_no_inicio}, {@code nao_voltou} ou {@code nunca_ocorreu}
     * @param logSemLinhas verdadeiro se o log inteiro parou, e não só a tarefa
     */
    public record Falha(String tipo, Map<String, String> chave, LocalDateTime de, LocalDateTime ate, long segundos,
            long ocorrenciasPerdidas, boolean logSemLinhas) {
    }

    /**
     * @param series quantas séries independentes a chave separou
     * @param menorSegundos menor distância entre duas ocorrências seguidas da mesma série
     * @param maiorSegundos maior distância
     * @param distancias quantas foram medidas
     * @param acimaDoLimite quantas passam do intervalo mais a tolerância sugeridos
     */
    public record Sugestao(double intervaloSegundos, double toleranciaSegundos, long ocorrencias, int series,
            double menorSegundos, double maiorSegundos, int distancias, long acimaDoLimite) {
    }

    LinhaDoTempo linhaDoTempo(UUID analise, String regras, LocalDateTime inicio, LocalDateTime fim) {
        try (Connection conexao = banco.getConnection()) {
            Map<String, List<Falha>> falhas = falhas(conexao, analise);
            List<HeartbeatObservado> heartbeats = new ArrayList<>();
            for (Heartbeat h : leitor.ler(regras).heartbeats()) {
                heartbeats.add(new HeartbeatObservado(h.id(), h.nome(), h.regra(), h.severidade(),
                        h.intervaloSegundos(), h.toleranciaSegundos(), series(conexao, analise, h),
                        falhas.getOrDefault(h.id(), List.of())));
            }
            return new LinhaDoTempo(inicio, fim, heartbeats, falhasCortadas(conexao, analise));
        } catch (SQLException e) {
            throw new IllegalStateException("Falha ao consultar os heartbeats", e);
        }
    }

    Sugestao sugerir(UUID analise, String regra, List<String> chave) {
        Map<Map<String, String>, List<LocalDateTime>> series = new LinkedHashMap<>();
        Set<String> vistos = new HashSet<>();
        long ocorrencias = 0;
        try (Connection conexao = banco.getConnection()) {
            // Fora de uma transação, o driver traria todas as linhas de uma vez.
            conexao.setAutoCommit(false);
            try (PreparedStatement consulta = conexao.prepareStatement("select host, ocorrido_em, " + CHAVE
                    + " from evento where analise_id = ? and regra = ? order by id")) {
                consulta.setArray(1, conexao.createArrayOf("text", chave.toArray()));
                consulta.setObject(2, analise);
                consulta.setString(3, regra);
                consulta.setFetchSize(LINHAS_POR_VEZ);
                try (ResultSet l = consulta.executeQuery()) {
                    while (l.next()) {
                        Map<String, String> campos = mapa(l.getString(3));
                        vistos.addAll(campos.keySet());
                        series.computeIfAbsent(VigiaHeartbeats.chave(chave, l.getString(1), campos),
                                c -> new ArrayList<>()).add(l.getObject(2, LocalDateTime.class));
                        ocorrencias++;
                    }
                }
            } finally {
                conexao.rollback();
                conexao.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Falha ao medir o intervalo", e);
        }
        if (ocorrencias == 0) {
            throw ErroApi.semResposta("A regra \"" + regra + "\" não reconheceu nenhum evento nesta análise");
        }
        for (String campo : chave) {
            if (!vistos.contains(campo)) {
                throw ErroApi.semResposta("Nenhum evento da regra \"" + regra + "\" tem o campo \"" + campo + "\"");
            }
        }
        SugestaoIntervalo.Medicao medicao = SugestaoIntervalo.medir(series.values()).orElseThrow(() -> ErroApi.semResposta(
                "Não há repetições suficientes para medir o intervalo: cada série precisa de ao menos duas "
                        + "ocorrências em horários diferentes"));
        return new Sugestao(medicao.sugestao().intervaloSegundos(), medicao.sugestao().toleranciaSegundos(),
                ocorrencias, series.size(), medicao.menor(), medicao.maior(), medicao.distancias(),
                medicao.acimaDoLimite());
    }

    private List<Serie> series(Connection conexao, UUID analise, Heartbeat heartbeat) throws SQLException {
        List<Serie> series = new ArrayList<>();
        try (PreparedStatement consulta = conexao.prepareStatement("""
                select host, chave, count(*), min(ocorrido_em), max(ocorrido_em)
                from (select host, ocorrido_em, %s chave from evento where analise_id = ? and regra = ?) e
                group by host, chave order by host, chave""".formatted(CHAVE))) {
            consulta.setArray(1, conexao.createArrayOf("text", heartbeat.chave().toArray()));
            consulta.setObject(2, analise);
            consulta.setString(3, heartbeat.regra());
            try (ResultSet l = consulta.executeQuery()) {
                while (l.next()) {
                    series.add(new Serie(
                            VigiaHeartbeats.chave(heartbeat.chave(), l.getString(1), mapa(l.getString(2))),
                            l.getLong(3), l.getObject(4, LocalDateTime.class), l.getObject(5, LocalDateTime.class)));
                }
            }
        }
        return series;
    }

    private Map<String, List<Falha>> falhas(Connection conexao, UUID analise) throws SQLException {
        Map<String, List<Falha>> falhas = new LinkedHashMap<>();
        try (PreparedStatement consulta = conexao.prepareStatement("""
                select heartbeat, tipo, chave, de, ate, ocorrencias_perdidas, log_sem_linhas
                from falha_heartbeat where analise_id = ? order by id""")) {
            consulta.setObject(1, analise);
            try (ResultSet l = consulta.executeQuery()) {
                while (l.next()) {
                    LocalDateTime de = l.getObject(4, LocalDateTime.class);
                    LocalDateTime ate = l.getObject(5, LocalDateTime.class);
                    falhas.computeIfAbsent(l.getString(1), h -> new ArrayList<>()).add(new Falha(l.getString(2),
                            mapa(l.getString(3)), de, ate, Math.round(Duration.between(de, ate).toMillis() / 1000.0),
                            l.getLong(6), l.getBoolean(7)));
                }
            }
        }
        return falhas;
    }

    private static long falhasCortadas(Connection conexao, UUID analise) throws SQLException {
        try (PreparedStatement consulta = conexao.prepareStatement("""
                select coalesce((relatorio->'cortados'->>'falhasHeartbeat')::bigint, 0) from analise where id = ?""")) {
            consulta.setObject(1, analise);
            try (ResultSet l = consulta.executeQuery()) {
                return l.next() ? l.getLong(1) : 0;
            }
        }
    }

    private Map<String, String> mapa(String texto) {
        try {
            return json.readValue(texto, new TypeReference<>() { });
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Chave ilegível no banco", e);
        }
    }
}
