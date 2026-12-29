package logspec.continuo;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import javax.sql.DataSource;
import logspec.erros.ErroApi;
import logspec.motor.leitura.DatadorDeLinhas;

/**
 * Guarda as linhas que as máquinas enviam. As linhas e o marcador mudam na mesma transação, e é isso que impede perda
 * e repetição. Usa JDBC para gravar em lote.
 */
@ApplicationScoped
public class Recepcao {

    /** O que o PostgreSQL não aceita em um texto: o caractere nulo e metade de um par UTF-16. */
    private static final Pattern IMPOSSIVEL_NO_BANCO = Pattern.compile("[\\x{0}\\x{D800}-\\x{DFFF}]");

    private final DataSource banco;
    private final ObjectMapper json;

    Recepcao(DataSource banco, ObjectMapper json) {
        this.banco = banco;
        this.json = json;
    }

    /** A página não continua de onde o servidor parou. */
    static final class MarcadorDiferenteException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        private final transient Marcador atual;

        MarcadorDiferenteException(Marcador atual) {
            super("O marcador anterior não é o que está gravado. Continue a partir do marcador desta resposta");
            this.atual = atual;
        }

        /** @return nulo se o log ainda não recebeu nada */
        Marcador atual() {
            return atual;
        }
    }

    private record LogTravado(UUID id, Marcador marcador) {
    }

    /** @param marcador o novo */
    record Recebida(UUID log, Marcador marcador) {
    }

    static ErroApi chaveRecusada() {
        return ErroApi.naoAutorizado("A chave de envio falta, está errada ou foi trocada");
    }

    boolean chaveExiste(String chaveSha256) {
        try (Connection conexao = banco.getConnection();
                PreparedStatement consulta = conexao.prepareStatement(
                        "select 1 from log_maquina where chave_sha256 = ?")) {
            consulta.setString(1, chaveSha256);
            try (ResultSet linha = consulta.executeQuery()) {
                return linha.next();
            }
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    /** @return nulo se o log ainda não recebeu nada */
    @Transactional
    Marcador marcador(String chaveSha256) {
        try (Connection conexao = banco.getConnection()) {
            return buscar(conexao, chaveSha256, "").marcador();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    @Transactional
    Recebida receber(String chaveSha256, Pagina pagina) {
        pagina.conferir();
        try (Connection conexao = banco.getConnection()) {
            // Com a trava, a mesma página enviada duas vezes ao mesmo tempo espera e encontra o marcador já mudado.
            // Se a chave foi trocada depois do filtro, a busca não acha mais nada.
            LogTravado log = buscar(conexao, chaveSha256, " for update");
            LocalDateTime anterior = dataAnterior(pagina, log.marcador());
            LocalDateTime ultima = gravarLinhas(conexao, log.id(), pagina.linhas(), anterior);
            Marcador novo = new Marcador(pagina.arquivo(), pagina.posicao(), ultima);
            gravarMarcador(conexao, log.id(), novo);
            return new Recebida(log.id(), novo);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private LogTravado buscar(Connection conexao, String chaveSha256, String trava) throws SQLException {
        try (PreparedStatement consulta = conexao.prepareStatement(
                "select id, marcador from log_maquina where chave_sha256 = ?" + trava)) {
            consulta.setString(1, chaveSha256);
            try (ResultSet linha = consulta.executeQuery()) {
                if (!linha.next()) {
                    throw chaveRecusada();
                }
                String marcador = linha.getString(2);
                return new LogTravado(linha.getObject(1, UUID.class),
                        marcador == null ? null : json.readValue(marcador, Marcador.class));
            }
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Marcador ilegível no banco", e);
        }
    }

    /** Confere se a página continua o que está gravado e diz a data da linha anterior a ela. */
    private static LocalDateTime dataAnterior(Pagina pagina, Marcador atual) {
        // Primeiro o marcador: quem está atrasado precisa do 409, mesmo que o resto também não bata.
        if (atual == null ? pagina.marcadorAnterior() != null : !atual.equals(pagina.marcadorAnterior())) {
            throw new MarcadorDiferenteException(atual);
        }
        if (atual == null) {
            if (pagina.dataReferencia() == null) {
                throw ErroApi.campoInvalido("dataReferencia", "No primeiro envio, informe a data da primeira linha");
            }
            return pagina.dataReferencia();
        }
        if (pagina.dataReferencia() != null && !pagina.dataReferencia().equals(atual.dataUltimaLinha())) {
            throw ErroApi.campoInvalido("dataReferencia", "Precisa ser a data da última linha gravada, "
                    + atual.dataUltimaLinha() + ", ou não vir");
        }
        if (pagina.arquivo().equals(atual.arquivo()) && pagina.posicao() <= atual.posicao()) {
            throw ErroApi.campoInvalido("posicao", "Precisa ser maior que a do marcador anterior, " + atual.posicao());
        }
        return atual.dataUltimaLinha();
    }

    /** @return a data da última linha */
    private static LocalDateTime gravarLinhas(Connection conexao, UUID log, List<String> linhas,
            LocalDateTime anterior) throws SQLException {
        long numero = ultimoNumero(conexao, log);
        LocalDateTime horario = anterior;
        DatadorDeLinhas datador = new DatadorDeLinhas(anterior);
        try (PreparedStatement insercao = conexao.prepareStatement("""
                insert into linha_log (log_id, numero, horario, texto, situacao)
                values (?, ?, ?, ?, 'NAO_PROCESSADA')""")) {
            for (String linha : linhas) {
                String texto = gravavel(linha);
                horario = datador.datar(texto);
                insercao.setObject(1, log);
                insercao.setLong(2, ++numero);
                insercao.setObject(3, horario);
                insercao.setString(4, texto);
                insercao.addBatch();
            }
            insercao.executeBatch();
        }
        return horario;
    }

    private static long ultimoNumero(Connection conexao, UUID log) throws SQLException {
        try (PreparedStatement consulta = conexao.prepareStatement(
                "select coalesce(max(numero), 0) from linha_log where log_id = ?")) {
            consulta.setObject(1, log);
            try (ResultSet linha = consulta.executeQuery()) {
                linha.next();
                return linha.getLong(1);
            }
        }
    }

    private void gravarMarcador(Connection conexao, UUID log, Marcador marcador) throws SQLException {
        try (PreparedStatement mudanca = conexao.prepareStatement(
                "update log_maquina set marcador = ?::jsonb, ultimo_recebimento = now() where id = ?")) {
            mudanca.setString(1, json.writeValueAsString(marcador));
            mudanca.setObject(2, log);
            mudanca.executeUpdate();
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** O {@code \r} do fim sai, como na leitura de um arquivo. */
    private static String gravavel(String linha) {
        String texto = linha.endsWith("\r") ? linha.substring(0, linha.length() - 1) : linha;
        return IMPOSSIVEL_NO_BANCO.matcher(texto).replaceAll("\uFFFD");
    }
}
