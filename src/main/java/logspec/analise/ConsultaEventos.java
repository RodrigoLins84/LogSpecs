package logspec.analise;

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
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import javax.sql.DataSource;
import logspec.motor.modelo.Severidade;

/** Eventos gravados de uma análise. Os valores do filtro só entram no SQL como parâmetros. */
@ApplicationScoped
public class ConsultaEventos {

    private static final String COLUNAS = """
            id, arquivo_ordem, linha, quantidade_linhas, ocorrido_em, host, processo, pid, cabecalho_interno,
            agrupamento, regra, categoria, severidade, repeticoes, campos, mensagem""";

    /** Na ordem usada pela consulta dos não reconhecidos. */
    private static final List<Severidade> GRAVIDADES =
            List.of(Severidade.INFO, Severidade.AVISO, Severidade.ERRO, Severidade.CRITICO);

    private static final int MAXIMO_COMPARADO = 100;
    private static final int LINHAS_POR_BUSCA = 2_000;
    private static final int VIZINHOS_ANTES = 10;
    private static final int VIZINHOS_DEPOIS = 99;

    private final DataSource banco;
    private final ObjectMapper json;

    ConsultaEventos(DataSource banco, ObjectMapper json) {
        this.banco = banco;
        this.json = json;
    }

    /**
     * Condições somadas; as nulas ou vazias não filtram.
     *
     * @param severidades qualquer uma delas
     * @param de inclusive
     * @param ate inclusive
     * @param texto trecho de qualquer linha do evento, sem diferenciar maiúsculas
     */
    record Filtro(List<Severidade> severidades, String categoria, String regra, String processo, LocalDateTime de,
            LocalDateTime ate, String texto, boolean naoReconhecidos) {
    }

    /**
     * @param arquivo posição do arquivo da primeira linha, a partir de 0
     * @param linha número da primeira linha no arquivo
     * @param regra nula se nenhuma regra casou
     */
    public record EventoResumido(long id, int arquivo, int linha, int quantidadeLinhas, LocalDateTime ocorridoEm,
            String host, String processo, String pid, String cabecalhoInterno, String agrupamento, String regra,
            String categoria, Severidade severidade, int repeticoes, Map<String, String> campos, String mensagem) {
    }

    /** @param total de eventos com o filtro, em todas as páginas */
    public record Pagina(List<EventoResumido> itens, long total, int pagina, int tamanho) {
    }

    public record LinhaDoEvento(int numero, String texto) {
    }

    /** @param linhas todas as linhas do evento, sem o cabeçalho do syslog */
    public record EventoDetalhado(EventoResumido evento, List<LinhaDoEvento> linhas) {
    }

    /**
     * Mensagens de um processo que só diferem nos números.
     *
     * @param mensagem com cada número trocado por {@code #}
     * @param ocorrencias conta também as repetições que o syslog resumiu em uma linha
     * @param severidade a mais grave do grupo
     * @param exemploId primeiro evento do grupo; em um log contínuo, o número da primeira linha dele
     */
    public record MensagemAgrupada(String processo, String mensagem, long eventos, long ocorrencias,
            Severidade severidade, LocalDateTime primeira, LocalDateTime ultima, long exemploId) {
    }

    /** @param total de grupos, em todas as páginas */
    public record PaginaDeMensagens(List<MensagemAgrupada> itens, long total, int pagina, int tamanho) {
    }

    /** Agrupa no banco: o relatório só guarda os primeiros não reconhecidos. Da mais frequente para a menos. */
    PaginaDeMensagens naoReconhecidos(UUID analise, int pagina, int tamanho) {
        try (Connection conexao = banco.getConnection()) {
            return mensagens(conexao, agrupados("evento", "analise_id = ? and regra is null"), List.of(analise), pagina, tamanho);
        } catch (SQLException e) {
            throw new IllegalStateException("Falha ao agrupar os não reconhecidos", e);
        }
    }

    /**
     * Um grupo por linha, com o menor id em {@code exemplo}. A tabela pode ser qualquer uma com as colunas de
     * {@code evento} que aparecem aqui.
     *
     * @param tabela texto fixo do código, nunca do pedido
     * @param condicao texto fixo do código, nunca do pedido
     */
    public static String agrupados(String tabela, String condicao) {
        return """
                select processo, regexp_replace(mensagem, '[0-9]+', '#', 'g') padrao, count(*) eventos,
                       sum(repeticoes) ocorrencias,
                       max(array_position(array['INFO','AVISO','ERRO','CRITICO'], severidade)) gravidade,
                       min(ocorrido_em) primeira, max(ocorrido_em) ultima, min(id) exemplo
                from\s""" + tabela + " where " + condicao + " group by 1, 2";
    }

    /** @param grupos texto fixo do código, com as colunas de {@link #agrupados} */
    public static PaginaDeMensagens mensagens(Connection conexao, String grupos, List<Object> parametros, int pagina,
            int tamanho) throws SQLException {
        List<MensagemAgrupada> itens = new ArrayList<>();
        long total = 0;
        List<Object> valores = new ArrayList<>(parametros);
        valores.add(tamanho);
        valores.add((long) pagina * tamanho);
        try (PreparedStatement consulta = preparar(conexao, "select g.*, count(*) over () total from (" + grupos
                + ") g order by ocorrencias desc, exemplo limit ? offset ?", valores);
                ResultSet l = consulta.executeQuery()) {
            while (l.next()) {
                itens.add(new MensagemAgrupada(l.getString("processo"), l.getString("padrao"),
                        l.getLong("eventos"), l.getLong("ocorrencias"),
                        GRAVIDADES.get(l.getInt("gravidade") - 1), l.getObject("primeira", LocalDateTime.class),
                        l.getObject("ultima", LocalDateTime.class), l.getLong("exemplo")));
                total = l.getLong("total");
            }
        }
        if (itens.isEmpty() && pagina > 0) {
            // Depois da última página não há linha para trazer o total.
            try (PreparedStatement contagem = preparar(conexao, "select count(*) from (" + grupos + ") g", parametros);
                    ResultSet l = contagem.executeQuery()) {
                l.next();
                total = l.getLong(1);
            }
        }
        return new PaginaDeMensagens(itens, total, pagina, tamanho);
    }

    /**
     * O que mudou nos não reconhecidos entre duas análises dos mesmos arquivos. Um evento é o mesmo se começa na
     * mesma linha.
     *
     * @param antes quantos eventos não reconhecidos havia
     * @param sairam mensagens de eventos que deixaram de ser não reconhecidos, da mais frequente para a menos
     * @param entraram mensagens que passaram a ser não reconhecidas
     * @param totalSairam de mensagens diferentes; a lista tem no máximo 100
     */
    public record Comparacao(long antes, long depois, List<MensagemAgrupada> sairam, long totalSairam,
            List<MensagemAgrupada> entraram, long totalEntraram) {
    }

    Comparacao comparar(UUID antes, UUID depois) {
        try (Connection conexao = banco.getConnection()) {
            PaginaDeMensagens sairam = soNaPrimeira(conexao, antes, depois);
            PaginaDeMensagens entraram = soNaPrimeira(conexao, depois, antes);
            return new Comparacao(contarNaoReconhecidos(conexao, antes), contarNaoReconhecidos(conexao, depois),
                    sairam.itens(), sairam.total(), entraram.itens(), entraram.total());
        } catch (SQLException e) {
            throw new IllegalStateException("Falha ao comparar as análises", e);
        }
    }

    private static PaginaDeMensagens soNaPrimeira(Connection conexao, UUID primeira, UUID segunda)
            throws SQLException {
        String grupos = agrupados("evento", """
                analise_id = ? and regra is null and not exists (
                    select 1 from evento o where o.analise_id = ? and o.regra is null
                        and o.arquivo_ordem = evento.arquivo_ordem and o.linha = evento.linha)""");
        return mensagens(conexao, grupos, List.of(primeira, segunda), 0, MAXIMO_COMPARADO);
    }

    private static long contarNaoReconhecidos(Connection conexao, UUID analise) throws SQLException {
        try (PreparedStatement consulta = preparar(conexao,
                "select count(*) from evento where analise_id = ? and regra is null", List.of(analise));
                ResultSet l = consulta.executeQuery()) {
            l.next();
            return l.getLong(1);
        }
    }

    Pagina pagina(UUID analise, Filtro filtro, int pagina, int tamanho) {
        List<Object> valores = new ArrayList<>();
        String onde = condicoes(analise, filtro, valores);
        try (Connection conexao = banco.getConnection()) {
            long total;
            try (PreparedStatement contagem = preparar(conexao, "select count(*) from evento where " + onde, valores);
                    ResultSet linha = contagem.executeQuery()) {
                linha.next();
                total = linha.getLong(1);
            }
            valores.add(tamanho);
            valores.add((long) pagina * tamanho);
            List<EventoResumido> itens = new ArrayList<>();
            try (PreparedStatement consulta = preparar(conexao, "select " + COLUNAS + " from evento where " + onde
                    + " order by ocorrido_em, id limit ? offset ?", valores);
                    ResultSet linhas = consulta.executeQuery()) {
                while (linhas.next()) {
                    itens.add(resumido(linhas));
                }
            }
            return new Pagina(itens, total, pagina, tamanho);
        } catch (SQLException e) {
            throw new IllegalStateException("Falha ao consultar os eventos", e);
        }
    }

    /** Onde está um evento nos arquivos. No log contínuo, o arquivo é sempre 0 e as linhas seguem a ordem de chegada. */
    public record Lugar(int arquivo, List<Long> linhas, int caracteres) {
    }

    /** Os primeiros eventos do filtro, na ordem do log. */
    List<Lugar> lugares(UUID analise, Filtro filtro, int maximo) {
        List<Object> valores = new ArrayList<>();
        String onde = condicoes(analise, filtro, valores);
        valores.add(maximo);
        try (Connection conexao = banco.getConnection()) {
            return lugares(conexao, onde + " order by id limit ?", valores);
        } catch (SQLException e) {
            throw new IllegalStateException("Falha ao localizar os eventos", e);
        }
    }

    /** Os eventos pedidos, na ordem do log. */
    List<Lugar> lugares(UUID analise, Collection<Long> ids) {
        try (Connection conexao = banco.getConnection()) {
            return lugares(conexao, "analise_id = ? and id = any(?) order by id",
                    List.of(analise, conexao.createArrayOf("bigint", ids.toArray())));
        } catch (SQLException e) {
            throw new IllegalStateException("Falha ao localizar os eventos", e);
        }
    }

    /** @param onde texto fixo do código, nunca do pedido */
    private static List<Lugar> lugares(Connection conexao, String onde, List<Object> valores) throws SQLException {
        try (PreparedStatement consulta = preparar(conexao,
                "select arquivo_ordem, linhas, length(texto) from evento where " + onde, valores);
                ResultSet l = consulta.executeQuery()) {
            List<Lugar> lugares = new ArrayList<>();
            while (l.next()) {
                Integer[] numeros = (Integer[]) l.getArray(2).getArray();
                lugares.add(new Lugar(l.getInt(1), Stream.of(numeros).map(Integer::longValue).toList(), l.getInt(3)));
            }
            return lugares;
        }
    }

    Optional<EventoDetalhado> detalhe(UUID analise, long evento) {
        try (Connection conexao = banco.getConnection();
                PreparedStatement consulta = preparar(conexao, "select " + COLUNAS
                        + ", linhas, texto from evento where analise_id = ? and id = ?", List.of(analise, evento));
                ResultSet linha = consulta.executeQuery()) {
            if (!linha.next()) {
                return Optional.empty();
            }
            Integer[] numeros = (Integer[]) linha.getArray("linhas").getArray();
            String[] textos = linha.getString("texto").split("\n", -1);
            List<LinhaDoEvento> linhas = new ArrayList<>();
            for (int i = 0; i < numeros.length; i++) {
                linhas.add(new LinhaDoEvento(numeros[i], textos[i]));
            }
            return Optional.of(new EventoDetalhado(resumido(linha), linhas));
        } catch (SQLException e) {
            throw new IllegalStateException("Falha ao consultar o evento", e);
        }
    }

    /** @param linhas sem o cabeçalho do syslog */
    public record TextoDoEvento(String processo, List<String> linhas) {
    }

    /** O texto dos eventos pedidos, na ordem do log. Os que não são da análise não vêm. */
    public List<TextoDoEvento> textos(UUID analise, Collection<Long> ids) {
        try (Connection conexao = banco.getConnection();
                PreparedStatement consulta = preparar(conexao,
                        "select processo, texto from evento where analise_id = ? and id = any(?) order by id",
                        List.of(analise, conexao.createArrayOf("bigint", ids.toArray())));
                ResultSet l = consulta.executeQuery()) {
            List<TextoDoEvento> textos = new ArrayList<>();
            while (l.next()) {
                textos.add(new TextoDoEvento(l.getString(1), List.of(l.getString(2).split("\n", -1))));
            }
            return textos;
        } catch (SQLException e) {
            throw new IllegalStateException("Falha ao consultar o texto dos eventos", e);
        }
    }

    /** Os eventos pedidos, na ordem do log. Os que não são da análise não vêm. */
    public List<EventoResumido> resumidos(UUID analise, Collection<Long> ids) {
        try (Connection conexao = banco.getConnection()) {
            return resumidos(conexao, "id = any(?) order by id",
                    List.of(analise, conexao.createArrayOf("bigint", ids.toArray())));
        } catch (SQLException e) {
            throw new IllegalStateException("Falha ao consultar os eventos", e);
        }
    }

    /**
     * Eventos com o mesmo host, processo e PID de um outro, em volta dele e na ordem do log, para escolher os que são do
     * mesmo grupo.
     *
     * @return com o próprio evento; vazio se ele não for da análise
     */
    List<EventoResumido> vizinhos(UUID analise, long evento) {
        String mesmaOrigem = """
                (host, processo) = (select host, processo from evento where analise_id = ? and id = ?)
                and pid is not distinct from (select pid from evento where analise_id = ? and id = ?) and id\s""";
        List<Object> valores = List.of(analise, analise, evento, analise, evento, evento);
        try (Connection conexao = banco.getConnection()) {
            List<EventoResumido> todos = new ArrayList<>(resumidos(conexao,
                    mesmaOrigem + "< ? order by id desc limit " + VIZINHOS_ANTES, valores).reversed());
            todos.addAll(resumidos(conexao, mesmaOrigem + ">= ? order by id limit " + (VIZINHOS_DEPOIS + 1), valores));
            return todos;
        } catch (SQLException e) {
            throw new IllegalStateException("Falha ao consultar os eventos vizinhos", e);
        }
    }

    /** @param resto texto fixo do código, nunca do pedido */
    private List<EventoResumido> resumidos(Connection conexao, String resto, List<Object> valores)
            throws SQLException {
        try (PreparedStatement consulta = preparar(conexao,
                "select " + COLUNAS + " from evento where analise_id = ? and " + resto, valores);
                ResultSet linhas = consulta.executeQuery()) {
            List<EventoResumido> eventos = new ArrayList<>();
            while (linhas.next()) {
                eventos.add(resumido(linhas));
            }
            return eventos;
        }
    }

    /** O que uma regra precisa saber de um evento para casar com ele. */
    public record EventoParaRegra(long id, String processo, String cabecalhoInterno, String agrupamento, String regra,
            String mensagem) {
    }

    /** Entrega todos os eventos dos processos, sem carregá-los de uma vez na memória. */
    public void percorrer(UUID analise, Collection<String> processos, Consumer<EventoParaRegra> saida) {
        try (Connection conexao = banco.getConnection()) {
            // O driver só busca em partes dentro de uma transação.
            conexao.setAutoCommit(false);
            try (PreparedStatement consulta = preparar(conexao, "select id, processo, cabecalho_interno, agrupamento,"
                    + " regra, mensagem from evento where analise_id = ? and processo = any(?)",
                    List.of(analise, conexao.createArrayOf("text", processos.toArray())))) {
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
            throw new IllegalStateException("Falha ao percorrer os eventos", e);
        }
    }

    private static String condicoes(UUID analise, Filtro filtro, List<Object> valores) {
        StringBuilder onde = new StringBuilder("analise_id = ?");
        valores.add(analise);
        if (!filtro.severidades().isEmpty()) {
            onde.append(" and severidade in (")
                    .append(String.join(", ", filtro.severidades().stream().map(s -> "?").toList())).append(')');
            filtro.severidades().forEach(s -> valores.add(s.name()));
        }
        acrescentar(onde, valores, "categoria = ?", filtro.categoria());
        acrescentar(onde, valores, "regra = ?", filtro.regra());
        acrescentar(onde, valores, "processo = ?", filtro.processo());
        acrescentar(onde, valores, "ocorrido_em >= ?", filtro.de());
        acrescentar(onde, valores, "ocorrido_em <= ?", filtro.ate());
        acrescentar(onde, valores, "texto ilike ? escape '\\'", contendo(filtro.texto()));
        if (filtro.naoReconhecidos()) {
            onde.append(" and regra is null");
        }
        return onde.toString();
    }

    private static void acrescentar(StringBuilder onde, List<Object> valores, String condicao, Object valor) {
        if (valor != null && !valor.equals("")) {
            onde.append(" and ").append(condicao);
            valores.add(valor);
        }
    }

    /** {@code %} e {@code _} digitados pelo usuário valem como texto. */
    private static String contendo(String texto) {
        return texto == null || texto.isEmpty() ? null
                : "%" + texto.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }

    private static PreparedStatement preparar(Connection conexao, String sql, List<Object> valores)
            throws SQLException {
        PreparedStatement comando = conexao.prepareStatement(sql);
        for (int i = 0; i < valores.size(); i++) {
            comando.setObject(i + 1, valores.get(i));
        }
        return comando;
    }

    private EventoResumido resumido(ResultSet l) throws SQLException {
        try {
            return new EventoResumido(l.getLong("id"), l.getInt("arquivo_ordem"), l.getInt("linha"),
                    l.getInt("quantidade_linhas"), l.getObject("ocorrido_em", LocalDateTime.class),
                    l.getString("host"), l.getString("processo"), l.getString("pid"),
                    l.getString("cabecalho_interno"), l.getString("agrupamento"), l.getString("regra"),
                    l.getString("categoria"), Severidade.valueOf(l.getString("severidade")), l.getInt("repeticoes"),
                    json.readValue(l.getString("campos"), new TypeReference<Map<String, String>>() { }),
                    l.getString("mensagem"));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Campos ilegíveis no banco", e);
        }
    }
}
