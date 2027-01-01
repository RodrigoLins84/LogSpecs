package logspec.continuo;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import javax.sql.DataSource;
import logspec.analise.ConsultaEventos;
import logspec.analise.ConsultaEventos.EventoParaRegra;
import logspec.analise.ConsultaEventos.EventoResumido;
import logspec.analise.ConsultaEventos.Lugar;
import logspec.analise.ConsultaEventos.TextoDoEvento;
import logspec.analise.ConsultaLinhas;
import logspec.erros.ErroApi;
import logspec.motor.leitura.LeitorRegistros;
import logspec.motor.leitura.Limpeza;
import logspec.motor.modelo.Severidade;

/**
 * Eventos de um log contínuo, para criar regras. Aqui um evento é identificado pelo número da primeira linha dele: o
 * id muda quando o período é reprocessado e deixa de seguir a ordem do log.
 */
@ApplicationScoped
public class EventosDoLog {

    /** Quando uma linha pedida não tem mais o evento que tinha, ou nunca teve. */
    public static final String LINHAS_MUDARAM =
            "Os eventos destas linhas mudaram ou não existem. Atualize a tela e marque as mensagens de novo";

    private static final int VIZINHOS_ANTES = 10;
    /** Com o próprio evento. */
    private static final int VIZINHOS_DEPOIS = 100;
    /** Sem este limite, um processo raro faria a busca percorrer o log inteiro. */
    private static final int LINHAS_EM_VOLTA = 2_000;
    private static final int LINHAS_POR_BUSCA = 2_000;
    /** O modelo só recebe o começo de uma linha longa. A folga é para o cabeçalho e as cores, que saem. */
    private static final int MAXIMO_DE_CARACTERES = 4_000;

    private final DataSource banco;
    private final ObjectMapper json;

    EventosDoLog(DataSource banco, ObjectMapper json) {
        this.banco = banco;
        this.json = json;
    }

    /** Da mais frequente para a menos. O período vale para o horário da primeira linha do evento. */
    ConsultaEventos.PaginaDeMensagens semRegra(UUID log, PainelDeLogs.Periodo periodo, int pagina, int tamanho) {
        String grupos = "select processo, padrao, eventos, ocorrencias, gravidade, primeira, ultima,"
                + " (select min(l.numero) from linha_log l where l.evento_id = a.exemplo) exemplo from ("
                + ConsultaEventos.agrupados("evento_continuo",
                        "log_id = ? and ocorrido_em between ? and ? and regra is null") + ") a";
        try (Connection conexao = banco.getConnection()) {
            return ConsultaEventos.mensagens(conexao, grupos, List.of(log, periodo.de(), periodo.ate()), pagina,
                    tamanho);
        } catch (SQLException e) {
            throw new IllegalStateException("Falha ao agrupar as mensagens sem regra", e);
        }
    }

    /**
     * @param numero da primeira linha
     * @param nomeDaRegra na versão usada; falta se nenhuma regra casou
     */
    public record EventoProximo(long numero, LocalDateTime ocorridoEm, String mensagem, String nomeDaRegra) {
    }

    /** @return com o evento da própria linha; vazio se ela não tiver um */
    List<EventoProximo> vizinhos(UUID log, long numero) {
        // "materialized" separa primeiro as linhas em volta. Sem isso, o PostgreSQL junta o log inteiro antes: 15 s com
        // 5 milhões de linhas.
        String sql = """
                with origem as materialized (
                  select e.host, e.processo, e.pid,
                    (select min(p.numero) from linha_log p where p.evento_id = e.id) numero
                  from linha_log l join evento_continuo e on e.id = l.evento_id where l.log_id = ? and l.numero = ?),
                em_volta as materialized (
                  select distinct evento_id id from linha_log where log_id = ? and numero between ? and ?),
                numerados as materialized (
                  select e.id, (select min(l.numero) from linha_log l where l.evento_id = e.id) numero
                  from em_volta join evento_continuo e on e.id = em_volta.id
                    join origem o on e.host = o.host and e.processo = o.processo and e.pid is not distinct from o.pid),
                escolhidos as (
                  (select * from numerados where numero < (select numero from origem) order by numero desc limit %d)
                  union all
                  (select * from numerados where numero >= (select numero from origem) order by numero limit %d))
                select n.numero, e.ocorrido_em, e.mensagem, coalesce((
                    select r ->> 'nome' from jsonb_array_elements(v.regras -> 'regras') r
                    where r ->> 'id' = e.regra limit 1), e.regra) nome_da_regra
                from escolhidos n join evento_continuo e on e.id = n.id join versao_regras v on v.id = e.versao_regras_id
                order by n.numero""".formatted(VIZINHOS_ANTES, VIZINHOS_DEPOIS);
        try (Connection conexao = banco.getConnection();
                PreparedStatement consulta = preparar(conexao, sql, log, numero, log, numero - LINHAS_EM_VOLTA,
                        numero + LINHAS_EM_VOLTA);
                ResultSet l = consulta.executeQuery()) {
            List<EventoProximo> vizinhos = new ArrayList<>();
            while (l.next()) {
                vizinhos.add(new EventoProximo(l.getLong(1), l.getObject(2, LocalDateTime.class), l.getString(3),
                        l.getString(4)));
            }
            return vizinhos;
        } catch (SQLException e) {
            throw new IllegalStateException("Falha ao consultar os eventos vizinhos", e);
        }
    }

    /** O conjunto de regras do tipo do log. */
    public UUID conjunto(UUID log) {
        try (Connection conexao = banco.getConnection();
                PreparedStatement consulta = preparar(conexao,
                        "select t.conjunto_id from log_maquina m join tipo_log t on t.id = m.tipo_id where m.id = ?",
                        log);
                ResultSet l = consulta.executeQuery()) {
            if (!l.next()) {
                throw ErroApi.naoEncontrado("Log não encontrado");
            }
            return l.getObject(1, UUID.class);
        } catch (SQLException e) {
            throw new IllegalStateException("Falha ao consultar as regras do log", e);
        }
    }

    /** Os eventos das linhas pedidas, na ordem de chegada. As que não têm evento não trazem nada. */
    public List<EventoResumido> resumidos(UUID log, Collection<Long> numeros) {
        try (Connection conexao = banco.getConnection();
                PreparedStatement consulta = preparar(conexao, """
                        select e.*, n.numero, n.quantidade from (
                          select evento_id, min(numero) numero, count(*) quantidade from linha_log
                          where evento_id in (select evento_id from linha_log where log_id = ? and numero = any(?))
                          group by evento_id) n join evento_continuo e on e.id = n.evento_id
                        order by n.numero""", log, conexao.createArrayOf("bigint", numeros.toArray()));
                ResultSet l = consulta.executeQuery()) {
            List<EventoResumido> eventos = new ArrayList<>();
            while (l.next()) {
                eventos.add(new EventoResumido(l.getLong("numero"), 0, Math.toIntExact(l.getLong("numero")),
                        l.getInt("quantidade"), l.getObject("ocorrido_em", LocalDateTime.class), l.getString("host"),
                        l.getString("processo"), l.getString("pid"), l.getString("cabecalho_interno"),
                        l.getString("agrupamento"), l.getString("regra"), l.getString("categoria"),
                        Severidade.valueOf(l.getString("severidade")), l.getInt("repeticoes"),
                        json.readValue(l.getString("campos"), new TypeReference<Map<String, String>>() { }),
                        l.getString("mensagem")));
            }
            return eventos;
        } catch (SQLException e) {
            throw new IllegalStateException("Falha ao consultar os eventos do log", e);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Campos ilegíveis no banco", e);
        }
    }

    /** As linhas dos eventos sem o cabeçalho do syslog, que traz o nome da máquina. */
    public List<TextoDoEvento> textos(UUID log, Collection<Long> numeros) {
        try (Connection conexao = banco.getConnection();
                PreparedStatement consulta = preparar(conexao, """
                        select e.id, e.processo, left(l.texto, %d)
                        from linha_log l join evento_continuo e on e.id = l.evento_id
                        where l.evento_id in (select evento_id from linha_log where log_id = ? and numero = any(?))
                        order by min(l.numero) over (partition by e.id), l.numero"""
                        .formatted(MAXIMO_DE_CARACTERES), log, conexao.createArrayOf("bigint", numeros.toArray()));
                ResultSet l = consulta.executeQuery()) {
            List<TextoDoEvento> textos = new ArrayList<>();
            long anterior = -1;
            while (l.next()) {
                if (l.getLong(1) != anterior) {
                    anterior = l.getLong(1);
                    textos.add(new TextoDoEvento(l.getString(2), new ArrayList<>()));
                }
                textos.getLast().linhas().add(LeitorRegistros.semCabecalho(Limpeza.limpar(l.getString(3))));
            }
            return textos;
        } catch (SQLException e) {
            throw new IllegalStateException("Falha ao consultar o texto dos eventos do log", e);
        }
    }

    /** As linhas dos eventos como foram recebidas, até o limite do teste de regras. */
    public List<String> originais(UUID log, Collection<Long> numeros) {
        try (Connection conexao = banco.getConnection()) {
            Object[] escolhidas = ConsultaLinhas.queCabem(lugares(conexao, log, numeros)).stream()
                    .flatMap(lugar -> lugar.linhas().stream()).toArray();
            try (PreparedStatement consulta = preparar(conexao,
                    "select texto from linha_log where log_id = ? and numero = any(?) order by numero", log,
                    conexao.createArrayOf("bigint", escolhidas));
                    ResultSet l = consulta.executeQuery()) {
                List<String> linhas = new ArrayList<>();
                while (l.next()) {
                    linhas.add(l.getString(1));
                }
                return linhas;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Falha ao consultar as linhas dos eventos do log", e);
        }
    }

    private static List<Lugar> lugares(Connection conexao, UUID log, Collection<Long> numeros) throws SQLException {
        try (PreparedStatement consulta = preparar(conexao, """
                select array_agg(numero order by numero), least(sum(length(texto)), %d) from linha_log
                where evento_id in (select evento_id from linha_log where log_id = ? and numero = any(?))
                group by evento_id order by min(numero)""".formatted(Integer.MAX_VALUE), log,
                conexao.createArrayOf("bigint", numeros.toArray()));
                ResultSet l = consulta.executeQuery()) {
            List<Lugar> lugares = new ArrayList<>();
            while (l.next()) {
                lugares.add(new Lugar(0, List.of((Long[]) l.getArray(1).getArray()), l.getInt(2)));
            }
            return lugares;
        }
    }

    /** Entrega os eventos do período destes processos, sem carregá-los de uma vez na memória. */
    public void percorrer(UUID log, PainelDeLogs.Periodo periodo, Collection<String> processos,
            Consumer<EventoParaRegra> saida) {
        try (Connection conexao = banco.getConnection()) {
            // O driver só busca em partes dentro de uma transação.
            conexao.setAutoCommit(false);
            try (PreparedStatement consulta = preparar(conexao, """
                    select (select min(l.numero) from linha_log l where l.evento_id = e.id), processo,
                      cabecalho_interno, agrupamento, regra, mensagem
                    from evento_continuo e
                    where log_id = ? and ocorrido_em between ? and ? and processo = any(?)""", log, periodo.de(),
                    periodo.ate(), conexao.createArrayOf("text", processos.toArray()))) {
                consulta.setFetchSize(LINHAS_POR_BUSCA);
                try (ResultSet l = consulta.executeQuery()) {
                    while (l.next()) {
                        saida.accept(new EventoParaRegra(l.getLong(1), l.getString(2), l.getString(3), l.getString(4),
                                l.getString(5), l.getString(6)));
                    }
                }
            } finally {
                conexao.rollback();
                conexao.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Falha ao percorrer os eventos do log", e);
        }
    }

    private static PreparedStatement preparar(Connection conexao, String sql, Object... valores) throws SQLException {
        PreparedStatement comando = conexao.prepareStatement(sql);
        for (int i = 0; i < valores.length; i++) {
            comando.setObject(i + 1, valores[i]);
        }
        return comando;
    }
}
