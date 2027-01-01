package logspec.continuo;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import javax.sql.DataSource;
import logspec.Api;
import logspec.motor.Analisador;
import logspec.motor.ConjuntoRegrasCompilado;
import logspec.motor.RegrasDeExemplo;
import logspec.motor.leitura.Fontes;
import logspec.motor.regra.Evento;

/** Log de uma máquina de mentira, com as regras do exemplo: envia pela API e consulta o banco. */
public final class LogDeTeste {

    private final DataSource banco;
    public final UUID id;
    public final String conjunto;
    public final ObjectNode regras;
    private final String chave;
    private Map<String, Object> marcador;
    private int posicao;

    public LogDeTeste(DataSource banco) {
        this.banco = banco;
        regras = Api.regras();
        conjunto = Api.enviarJson("/api/conjuntos", Map.of("regras", regras)).statusCode(201)
                .extract().path("conjuntoId");
        String tipo = Api.enviarJson("/api/tipos-de-log",
                Map.of("nome", "tipo-" + UUID.randomUUID(), "conjuntoId", conjunto)).statusCode(201)
                .extract().path("id");
        ValidatableResponse criado = Api.enviarJson("/api/logs", Map.of("nome", "syslog",
                "maquina", "maquina-" + UUID.randomUUID(), "caminho", "/var/log/syslog", "tipoId", tipo))
                .statusCode(201);
        id = UUID.fromString(criado.extract().path("log.id"));
        chave = criado.extract().path("chave");
    }

    public void enviar(String... linhas) {
        enviar(List.of(linhas));
    }

    void enviar(List<String> linhas) {
        Map<String, Object> pagina = new HashMap<>();
        pagina.put("marcadorAnterior", marcador);
        if (marcador == null) {
            pagina.put("dataReferencia", "2026-09-07T21:00:00");
        }
        pagina.put("arquivo", "9f".repeat(32));
        pagina.put("posicao", ++posicao);
        pagina.put("linhas", linhas);
        marcador = given().header("Authorization", "Bearer " + chave).contentType(ContentType.JSON)
                .body(Api.JSON.valueToTree(pagina).toString()).post("/api/recepcao/paginas")
                .then().statusCode(200).extract().path("marcador");
    }

    /** Como se a última página tivesse chegado há esse tempo. */
    void ultimoRecebimentoHa(int segundos) {
        executar("update log_maquina set ultimo_recebimento = now() - make_interval(secs => " + segundos
                + ") where id = ?");
    }

    /** Aplica as regras a tudo, sem esperar mais linhas. */
    public void fechar(Processador processador) {
        ultimoRecebimentoHa(3600);
        while (processador.processarLote(id, () -> false)) {
            // segue até o fim
        }
    }

    void executar(String sql) {
        try (Connection conexao = banco.getConnection(); PreparedStatement mudanca = conexao.prepareStatement(sql)) {
            mudanca.setObject(1, id);
            mudanca.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Uma linha por resultado, com as colunas separadas por {@code |}. O {@code ?} é o log. */
    List<String> consultar(String sql) {
        try (Connection conexao = banco.getConnection(); PreparedStatement consulta = conexao.prepareStatement(sql)) {
            consulta.setObject(1, id);
            List<String> linhas = new ArrayList<>();
            try (ResultSet resultado = consulta.executeQuery()) {
                while (resultado.next()) {
                    List<String> colunas = new ArrayList<>();
                    for (int i = 1; i <= resultado.getMetaData().getColumnCount(); i++) {
                        colunas.add(resultado.getString(i));
                    }
                    linhas.add(String.join("|", colunas));
                }
            }
            return linhas;
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Situação de cada linha, na ordem de chegada. */
    List<String> situacoes() {
        return consultar("select situacao from linha_log where log_id = ? order by numero");
    }

    /** Números das linhas de cada evento, na ordem da primeira linha. */
    List<String> linhasDosEventos() {
        return consultar("""
                select string_agg(numero::text, ',' order by numero) from linha_log
                where log_id = ? and evento_id is not null group by evento_id order by min(numero)""");
    }

    /** O que está gravado tem de ser igual à análise do arquivo inteiro com as mesmas regras. */
    void conferir(List<String> enviadas) throws IOException {
        List<Evento> inteiro = new ArrayList<>();
        ConjuntoRegrasCompilado compiladas = RegrasDeExemplo.compilar();
        Analisador.analisar(compiladas, List.of(Fontes.texto(enviadas.toArray(String[]::new))),
                LocalDate.parse("2026-09-08"), inteiro::add);
        assertEquals(inteiro.stream().map(LogDeTeste::descrever).toList(), eventos());

        // Nenhuma linha sem situação, e a situação segue a regra do evento.
        assertEquals(List.of("0|0|0|" + enviadas.size()), consultar("""
                select count(*) filter (where l.situacao = 'NAO_PROCESSADA'), count(*) filter (where e.id is null),
                  count(*) filter (where (l.situacao = 'PROCESSADA') <> (e.regra is not null)), count(*)
                from linha_log l left join evento_continuo e on e.id = l.evento_id where l.log_id = ?"""));
    }

    private List<String> eventos() {
        try (Connection conexao = banco.getConnection(); PreparedStatement consulta = conexao.prepareStatement("""
                select e.ocorrido_em, e.host, e.processo, e.pid, e.cabecalho_interno, e.agrupamento, e.regra,
                  e.categoria, e.severidade, e.repeticoes, e.campos, e.mensagem,
                  (select array_agg(l.numero order by l.numero) from linha_log l where l.evento_id = e.id) as linhas
                from evento_continuo e where e.log_id = ?
                order by (select min(l.numero) from linha_log l where l.evento_id = e.id), e.id""")) {
            consulta.setObject(1, id);
            List<String> eventos = new ArrayList<>();
            try (ResultSet e = consulta.executeQuery()) {
                while (e.next()) {
                    Object linhas = e.getArray(13) == null ? List.of() : List.of((Object[]) e.getArray(13).getArray());
                    eventos.add(descrever(e.getObject(1, LocalDateTime.class), e.getString(2), e.getString(3),
                            e.getString(4), e.getString(5), e.getString(6), e.getString(7), e.getString(8),
                            e.getString(9), e.getInt(10), Api.JSON.readTree(e.getString(11)), e.getString(12), linhas));
                }
            }
            return eventos;
        } catch (SQLException | IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String descrever(Evento e) {
        // O jsonb guarda as chaves em outra ordem, então a comparação passa pela mesma ordenação.
        return descrever(e.registro().horario(), e.registro().host(), e.registro().processo(), e.registro().pid(),
                e.cabecalhoInterno(), e.agrupamento(), e.regra(), e.categoria(), e.severidade().name(),
                e.registro().repeticoes(), Api.JSON.valueToTree(e.campos()), e.mensagem(), e.linhas());
    }

    private static String descrever(Object... partes) {
        List<String> textos = new ArrayList<>();
        for (Object parte : partes) {
            textos.add(parte instanceof ObjectNode campos
                    ? new TreeMap<>(Api.JSON.convertValue(campos, Map.class)).toString()
                    : String.valueOf(parte));
        }
        return String.join("|", textos);
    }
}
