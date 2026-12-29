package logspec.enviador;

import java.io.IOException;
import java.io.Reader;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;

/** O arquivo {@code .properties} de um log, em UTF-8. */
final class Configuracao {

    private static final Set<String> CAMPOS = Set.of("servidor", "chave", "arquivo", "estado", "rotacionados");

    private final URI servidor;
    private final String chave;
    private final Path arquivo;
    private final Path estado;
    private final Path rotacionados;

    private Configuracao(URI servidor, String chave, Path arquivo, Path estado, Path rotacionados) {
        this.servidor = servidor;
        this.chave = chave;
        this.arquivo = arquivo;
        this.estado = estado;
        this.rotacionados = rotacionados;
    }

    static Configuracao ler(Path caminho) throws FalhaException {
        Properties valores = new Properties();
        try (Reader leitor = Files.newBufferedReader(caminho, StandardCharsets.UTF_8)) {
            valores.load(leitor);
        } catch (NoSuchFileException e) {
            throw new FalhaException("Não achei a configuração " + caminho, e);
        } catch (IOException | IllegalArgumentException e) {
            throw new FalhaException("Não consegui ler a configuração " + caminho + ": " + e, e);
        }
        Set<String> desconhecidos = new TreeSet<>(valores.stringPropertyNames());
        desconhecidos.removeAll(CAMPOS);
        if (!desconhecidos.isEmpty()) {
            throw new FalhaException("Campo desconhecido em " + caminho + ": " + String.join(", ", desconhecidos));
        }
        String chave = obrigatorio(valores, "chave", caminho);
        // A chave não vai na mensagem: a saída do cron pode ir para um e-mail ou para o próprio log.
        if (!chave.chars().allMatch(c -> c > ' ' && c < 0x7F)) {
            throw new FalhaException("O campo chave de " + caminho + " tem caracteres inválidos");
        }
        return new Configuracao(endereco(obrigatorio(valores, "servidor", caminho)), chave,
                absoluto(valores, "arquivo", caminho), absoluto(valores, "estado", caminho),
                valores.containsKey("rotacionados") ? absoluto(valores, "rotacionados", caminho) : null);
    }

    URI servidor() {
        return servidor;
    }

    String chave() {
        return chave;
    }

    Path arquivo() {
        return arquivo;
    }

    Path estado() {
        return estado;
    }

    /** @return outra pasta em que procurar os arquivos rotacionados, ou nulo */
    Path rotacionados() {
        return rotacionados;
    }

    private static String obrigatorio(Properties valores, String campo, Path caminho) throws FalhaException {
        String valor = valores.getProperty(campo, "").strip();
        if (valor.isEmpty()) {
            throw new FalhaException("Falta o campo " + campo + " em " + caminho);
        }
        return valor;
    }

    /** O cron roda em outra pasta, e um caminho relativo apontaria para outro arquivo. */
    private static Path absoluto(Properties valores, String campo, Path caminho) throws FalhaException {
        String valor = obrigatorio(valores, campo, caminho);
        try {
            Path resultado = Path.of(valor);
            if (resultado.isAbsolute()) {
                return resultado;
            }
        } catch (InvalidPathException e) {
            throw new FalhaException("Caminho inválido no campo " + campo + ": " + valor, e);
        }
        throw new FalhaException("O campo " + campo + " precisa do caminho completo, a partir de /: " + valor);
    }

    private static URI endereco(String valor) throws FalhaException {
        try {
            URI uri = new URI(valor.replaceAll("/+$", ""));
            boolean http = "http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme());
            if (http && uri.getHost() != null && uri.getRawPath().isEmpty() && uri.getRawQuery() == null
                    && uri.getRawFragment() == null && uri.getRawUserInfo() == null) {
                return uri;
            }
        } catch (URISyntaxException e) {
            throw new FalhaException("Endereço inválido no campo servidor: " + valor, e);
        }
        throw new FalhaException("O campo servidor deve ser como http://10.8.0.1:8080, e não " + valor);
    }
}
