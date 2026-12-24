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
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import javax.sql.DataSource;
import logspec.motor.modelo.Severidade;

/** Eventos gravados de uma análise. Os valores do filtro só entram no SQL como parâmetros. */
@ApplicationScoped
public class ConsultaEventos {

    private static final String COLUNAS = """
            id, arquivo_ordem, linha, quantidade_linhas, ocorrido_em, host, processo, pid, cabecalho_interno,
            agrupamento, regra, categoria, severidade, repeticoes, campos, mensagem""";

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
