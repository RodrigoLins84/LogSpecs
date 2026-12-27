package logspec.assistente;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import java.net.URI;
import java.net.URISyntaxException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Locale;
import javax.sql.DataSource;
import logspec.erros.ErroApi;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/** Onde está o LM Studio e qual modelo usar. Fica na tabela {@code configuracao}. */
@ApplicationScoped
public class Configuracoes {

    static final String ENDERECO_PADRAO = "http://localhost:1234/v1";
    private static final String CHAVE = "assistente";
    private static final int MAXIMO_DE_CARACTERES = 500;

    private final DataSource banco;
    private final ObjectMapper json;

    Configuracoes(DataSource banco, ObjectMapper json) {
        this.banco = banco;
        this.json = json;
    }

    /**
     * @param endereco até o {@code /v1}, sem barra no fim
     * @param modelo falta enquanto o usuário não escolher um
     */
    public record Configuracao(@Schema(required = true) String endereco, String modelo) {
    }

    public Configuracao ler() {
        try (Connection conexao = banco.getConnection();
                PreparedStatement consulta = conexao.prepareStatement(
                        "select valor from configuracao where chave = ?")) {
            consulta.setString(1, CHAVE);
            try (ResultSet linha = consulta.executeQuery()) {
                return linha.next() ? json.readValue(linha.getString(1), Configuracao.class)
                        : new Configuracao(ENDERECO_PADRAO, null);
            }
        } catch (SQLException | JsonProcessingException e) {
            throw new IllegalStateException("Falha ao ler a configuração do assistente", e);
        }
    }

    /** @return o que foi gravado, com o endereço arrumado */
    public Configuracao gravar(Configuracao nova) {
        if (nova == null || nova.endereco() == null) {
            throw ErroApi.pedidoInvalido("Informe o endereço do LM Studio");
        }
        Configuracao arrumada = new Configuracao(endereco(nova.endereco()), modelo(nova.modelo()));
        try (Connection conexao = banco.getConnection();
                PreparedStatement comando = conexao.prepareStatement("insert into configuracao (chave, valor)"
                        + " values (?, cast(? as jsonb)) on conflict (chave) do update set valor = excluded.valor")) {
            comando.setString(1, CHAVE);
            comando.setString(2, json.writeValueAsString(arrumada));
            comando.executeUpdate();
        } catch (SQLException | JsonProcessingException e) {
            throw new IllegalStateException("Falha ao gravar a configuração do assistente", e);
        }
        return arrumada;
    }

    private static String endereco(String digitado) {
        String texto = digitado.strip().replaceFirst("/+$", "");
        URI endereco;
        try {
            endereco = new URI(texto);
        } catch (URISyntaxException e) {
            throw enderecoInvalido();
        }
        String esquema = endereco.getScheme() == null ? "" : endereco.getScheme().toLowerCase(Locale.ROOT);
        if (texto.length() > MAXIMO_DE_CARACTERES || !(esquema.equals("http") || esquema.equals("https"))
                || endereco.getHost() == null || endereco.getPort() > 65_535) {
            throw enderecoInvalido();
        }
        if (endereco.getRawUserInfo() != null || endereco.getRawQuery() != null
                || endereco.getRawFragment() != null) {
            throw ErroApi.pedidoInvalido("O endereço não pode ter usuário, senha, \"?\" nem \"#\"");
        }
        return texto;
    }

    private static ErroApi enderecoInvalido() {
        return ErroApi.pedidoInvalido("Endereço inválido. Use o formato " + ENDERECO_PADRAO + ", com http ou https");
    }

    private static String modelo(String digitado) {
        if (digitado == null || digitado.isBlank()) {
            return null;
        }
        if (digitado.length() > MAXIMO_DE_CARACTERES || digitado.indexOf('\0') >= 0) {
            throw ErroApi.pedidoInvalido("Nome de modelo inválido");
        }
        return digitado;
    }
}
