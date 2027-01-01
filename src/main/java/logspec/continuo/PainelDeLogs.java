package logspec.continuo;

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
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import javax.sql.DataSource;
import logspec.erros.ErroApi;
import logspec.motor.leitura.Limpeza;
import logspec.motor.modelo.Severidade;

/** Consultas das telas Logs e Log. Os valores do pedido só entram no SQL como parâmetros. */
@ApplicationScoped
public class PainelDeLogs {

    /** Linhas pedidas de uma vez: o log não tem limite, e um filtro de texto lê o período inteiro. */
    static final Duration MAXIMO_POR_PAGINA = Duration.ofHours(24);
    /** Uma linha pode ter 1 MB. A lista mostra só o começo. */
    static final int MAXIMO_DE_CARACTERES = 2000;
    /** De um grupo, no detalhe. */
    static final int MAXIMO_DE_LINHAS_DO_EVENTO = 1000;

    private static final String CONTAGEM = """
            select count(*), count(*) filter (where situacao = 'NAO_PROCESSADA'),
              count(*) filter (where situacao = 'PROCESSADA'), count(*) filter (where situacao = 'SEM_REGRA')
            from linha_log where log_id = ?""";

    private final DataSource banco;
    private final ObjectMapper json;

    PainelDeLogs(DataSource banco, ObjectMapper json) {
        this.banco = banco;
        this.json = json;
    }

    /** Os dois extremos entram. */
    public record Periodo(LocalDateTime de, LocalDateTime ate) {

        /** Recusa o pedido se faltar um dos extremos ou se eles não formarem um período. */
        public static Periodo conferido(LocalDateTime de, LocalDateTime ate) {
            if (de == null) {
                throw ErroApi.campoInvalido("de", "Informe o início do período");
            }
            if (ate == null) {
                throw ErroApi.campoInvalido("ate", "Informe o fim do período");
            }
            Campos.ano("de", de);
            Campos.ano("ate", ate);
            if (ate.isBefore(de)) {
                throw ErroApi.campoInvalido("ate", "O fim do período não pode ser antes do início");
            }
            return new Periodo(de, ate);
        }
    }

    /** Do menor ao maior horário das linhas de um log. */
    public record PeriodoGuardado(LocalDateTime inicio, LocalDateTime fim) {
    }

    /** @param total soma das três situações */
    public record ContagemDeLinhas(long total, long naoProcessadas, long processadas, long semRegra) {
    }

    /**
     * Linhas pela severidade do evento de cada uma.
     *
     * @param semSeveridade as que não têm evento: ainda não processadas ou anteriores ao primeiro evento do log
     */
    public record ContagemPorSeveridade(long critico, long erro, long aviso, long info, long semSeveridade) {
    }

    /**
     * @param numero ordem de chegada, a partir de 1
     * @param severidade do evento; falta se a linha não tiver um
     * @param texto sem as cores do terminal
     * @param cortada se o texto continua
     */
    public record LinhaDoPainel(long numero, LocalDateTime horario, SituacaoDaLinha situacao, Severidade severidade,
            String texto, boolean cortada) {
    }

    /** @param total de linhas com o filtro, em todas as páginas */
    public record PaginaDeLinhas(List<LinhaDoPainel> itens, long total, int pagina, int tamanho) {
    }

    /** @param evento falta se a linha ainda não foi processada, ou se veio antes do primeiro evento do log */
    public record LinhaDetalhada(LinhaDoPainel linha, EventoDaLinha evento) {
    }

    /**
     * @param nomeDaRegra na versão usada; vazio se nenhuma regra casou
     * @param quantidadeDeLinhas do grupo; a lista tem no máximo 1.000
     */
    public record EventoDaLinha(long id, LocalDateTime ocorridoEm, String host, String processo, String pid,
            String cabecalhoInterno, String agrupamento, String regra, String nomeDaRegra, String categoria,
            Severidade severidade, int repeticoes, Map<String, String> campos, String mensagem, String conjunto,
            int versao, long quantidadeDeLinhas, List<LinhaDoPainel> linhas) {
    }

    /** @return nulo se o log não tiver linhas */
    PeriodoGuardado periodo(UUID log) {
        try (Connection conexao = banco.getConnection();
                PreparedStatement consulta = preparar(conexao,
                        "select min(horario), max(horario) from linha_log where log_id = ?", List.of(log));
                ResultSet l = consulta.executeQuery()) {
            l.next();
            LocalDateTime inicio = l.getObject(1, LocalDateTime.class);
            return inicio == null ? null : new PeriodoGuardado(inicio, l.getObject(2, LocalDateTime.class));
        } catch (SQLException e) {
            throw new IllegalStateException("Falha ao consultar o período do log", e);
        }
    }

    /** O log inteiro. */
    ContagemDeLinhas contar(UUID log) {
        return contar(CONTAGEM, List.of(log));
    }

    ContagemDeLinhas contar(UUID log, Periodo periodo) {
        return contar(CONTAGEM + " and horario between ? and ?", List.of(log, periodo.de(), periodo.ate()));
    }

    /** Todas as linhas de um grupo contam, e não só a primeira. */
    ContagemPorSeveridade contarPorSeveridade(UUID log, Periodo periodo) {
        try (Connection conexao = banco.getConnection();
                PreparedStatement consulta = preparar(conexao, """
                        select count(*) filter (where e.severidade = 'CRITICO'),
                          count(*) filter (where e.severidade = 'ERRO'),
                          count(*) filter (where e.severidade = 'AVISO'),
                          count(*) filter (where e.severidade = 'INFO'), count(*) filter (where e.id is null)
                        from linha_log l left join evento_continuo e on e.id = l.evento_id
                        where l.log_id = ? and l.horario between ? and ?""", List.of(log, periodo.de(), periodo.ate()));
                ResultSet l = consulta.executeQuery()) {
            l.next();
            return new ContagemPorSeveridade(l.getLong(1), l.getLong(2), l.getLong(3), l.getLong(4), l.getLong(5));
        } catch (SQLException e) {
            throw new IllegalStateException("Falha ao contar as linhas por severidade", e);
        }
    }

    private ContagemDeLinhas contar(String sql, List<Object> valores) {
        try (Connection conexao = banco.getConnection();
                PreparedStatement consulta = preparar(conexao, sql, valores);
                ResultSet l = consulta.executeQuery()) {
            l.next();
            return new ContagemDeLinhas(l.getLong(1), l.getLong(2), l.getLong(3), l.getLong(4));
        } catch (SQLException e) {
            throw new IllegalStateException("Falha ao contar as linhas do log", e);
        }
    }

    /**
     * Na ordem de chegada.
     *
     * @param situacoes qualquer uma delas; vazia não filtra
     * @param severidades do evento da linha, qualquer uma delas; vazia não filtra. Sem evento, a linha fica de fora
     * @param texto nulo ou vazio não filtra
     */
    PaginaDeLinhas linhas(UUID log, Periodo periodo, List<SituacaoDaLinha> situacoes, List<Severidade> severidades,
            String texto, int pagina, int tamanho) {
        List<Object> valores = new ArrayList<>(List.of(log, periodo.de(), periodo.ate()));
        StringBuilder filtro = new StringBuilder();
        if (!situacoes.isEmpty()) {
            filtro.append(" and situacao in (").append(String.join(", ", situacoes.stream().map(s -> "?").toList()))
                    .append(')');
            situacoes.forEach(s -> valores.add(s.name()));
        }
        if (!severidades.isEmpty()) {
            filtro.append(" and exists (select 1 from evento_continuo e where e.id = linha_log.evento_id"
                    + " and e.severidade in (")
                    .append(String.join(", ", severidades.stream().map(s -> "?").toList())).append("))");
            severidades.forEach(s -> valores.add(s.name()));
        }
        if (texto != null && !texto.isEmpty()) {
            filtro.append(" and texto ilike ? escape '\\'");
            valores.add("%" + texto.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
        }
        valores.addAll(List.of(tamanho, (long) pagina * tamanho, log));
        // "materialized" separa primeiro o período. Sem isso, a ordem por número faz o PostgreSQL percorrer o log
        // desde o começo até achar o período: 0,7 s em vez de 0,02 s, com 5 milhões de linhas.
        String sql = "with periodo as materialized (select numero from linha_log"
                + " where log_id = ? and horario between ? and ?" + filtro + """
                ), escolhidas as (select numero from periodo order by numero limit ? offset ?)
                select (select count(*) from periodo) total, l.numero, l.horario, l.situacao, e.severidade,
                  left(l.texto, %1$d) texto, length(l.texto) > %1$d cortada
                from (select 1) sempre left join (escolhidas join linha_log l on l.log_id = ?
                  and l.numero = escolhidas.numero left join evento_continuo e on e.id = l.evento_id) on true
                order by l.numero""".formatted(MAXIMO_DE_CARACTERES);
        try (Connection conexao = banco.getConnection();
                PreparedStatement consulta = preparar(conexao, sql, valores);
                ResultSet l = consulta.executeQuery()) {
            List<LinhaDoPainel> itens = new ArrayList<>();
            long total = 0;
            while (l.next()) {
                total = l.getLong("total");
                // Depois da última página vem só o total.
                if (l.getObject("numero") != null) {
                    itens.add(linha(l));
                }
            }
            return new PaginaDeLinhas(itens, total, pagina, tamanho);
        } catch (SQLException e) {
            throw new IllegalStateException("Falha ao consultar as linhas do log", e);
        }
    }

    Optional<LinhaDetalhada> linha(UUID log, long numero) {
        try (Connection conexao = banco.getConnection();
                PreparedStatement consulta = preparar(conexao, """
                        select l.numero, l.horario, l.situacao, e.severidade, l.texto, false cortada, l.evento_id
                        from linha_log l left join evento_continuo e on e.id = l.evento_id
                        where l.log_id = ? and l.numero = ?""", List.of(log, numero));
                ResultSet l = consulta.executeQuery()) {
            if (!l.next()) {
                return Optional.empty();
            }
            Long evento = l.getObject("evento_id", Long.class);
            return Optional.of(new LinhaDetalhada(linha(l), evento == null ? null : evento(conexao, evento)));
        } catch (SQLException e) {
            throw new IllegalStateException("Falha ao consultar a linha do log", e);
        }
    }

    /** @return nulo se um reprocessamento acabou de apagar o evento */
    private EventoDaLinha evento(Connection conexao, long id) throws SQLException {
        try (PreparedStatement consulta = preparar(conexao, """
                select e.*, c.nome conjunto, v.numero versao,
                  (select r ->> 'nome' from jsonb_array_elements(v.regras -> 'regras') r
                   where r ->> 'id' = e.regra limit 1) nome_da_regra,
                  (select count(*) from linha_log l where l.evento_id = e.id) quantidade
                from evento_continuo e join versao_regras v on v.id = e.versao_regras_id
                  join conjunto_regras c on c.id = v.conjunto_id
                where e.id = ?""", List.of(id));
                ResultSet e = consulta.executeQuery()) {
            if (!e.next()) {
                return null;
            }
            String regra = e.getString("regra");
            String nome = e.getString("nome_da_regra");
            return new EventoDaLinha(id, e.getObject("ocorrido_em", LocalDateTime.class), e.getString("host"),
                    e.getString("processo"), e.getString("pid"), e.getString("cabecalho_interno"),
                    e.getString("agrupamento"), regra, nome != null ? nome : regra == null ? "" : regra,
                    e.getString("categoria"), Severidade.valueOf(e.getString("severidade")), e.getInt("repeticoes"),
                    json.readValue(e.getString("campos"), new TypeReference<Map<String, String>>() { }),
                    e.getString("mensagem"), e.getString("conjunto"), e.getInt("versao"), e.getLong("quantidade"),
                    linhasDoEvento(conexao, id));
        } catch (JsonProcessingException erro) {
            throw new IllegalStateException("Campos ilegíveis no banco", erro);
        }
    }

    private static List<LinhaDoPainel> linhasDoEvento(Connection conexao, long evento) throws SQLException {
        try (PreparedStatement consulta = preparar(conexao, """
                select l.numero, l.horario, l.situacao, e.severidade, left(l.texto, %1$d) texto,
                  length(l.texto) > %1$d cortada
                from linha_log l join evento_continuo e on e.id = l.evento_id
                where l.evento_id = ? order by l.numero limit ?""".formatted(MAXIMO_DE_CARACTERES),
                List.of(evento, MAXIMO_DE_LINHAS_DO_EVENTO));
                ResultSet l = consulta.executeQuery()) {
            List<LinhaDoPainel> linhas = new ArrayList<>();
            while (l.next()) {
                linhas.add(linha(l));
            }
            return linhas;
        }
    }

    private static LinhaDoPainel linha(ResultSet l) throws SQLException {
        String severidade = l.getString("severidade");
        return new LinhaDoPainel(l.getLong("numero"), l.getObject("horario", LocalDateTime.class),
                SituacaoDaLinha.valueOf(l.getString("situacao")),
                severidade == null ? null : Severidade.valueOf(severidade), Limpeza.limpar(l.getString("texto")),
                l.getBoolean("cortada"));
    }

    private static PreparedStatement preparar(Connection conexao, String sql, List<Object> valores)
            throws SQLException {
        PreparedStatement comando = conexao.prepareStatement(sql);
        for (int i = 0; i < valores.size(); i++) {
            comando.setObject(i + 1, valores.get(i));
        }
        return comando;
    }
}
