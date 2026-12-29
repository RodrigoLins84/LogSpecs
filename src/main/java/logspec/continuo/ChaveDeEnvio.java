package logspec.continuo;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Chave que identifica um log no envio: 256 bits aleatórios. Com tantos bits, um SHA-256 sem sal já impede descobrir
 * a chave a partir do banco.
 */
final class ChaveDeEnvio {

    private static final SecureRandom ALEATORIO = new SecureRandom();

    /** 32 bytes em base64url. */
    private static final Pattern FORMATO = Pattern.compile("[A-Za-z0-9_-]{43}");

    private final String valor;

    private ChaveDeEnvio(String valor) {
        this.valor = valor;
    }

    static ChaveDeEnvio nova() {
        byte[] bytes = new byte[32];
        ALEATORIO.nextBytes(bytes);
        return new ChaveDeEnvio(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes));
    }

    /** @return vazio se o texto não tiver a forma de uma chave */
    static Optional<ChaveDeEnvio> ler(String texto) {
        return FORMATO.matcher(texto).matches() ? Optional.of(new ChaveDeEnvio(texto)) : Optional.empty();
    }

    /** Só para a resposta a quem criou ou trocou a chave. */
    String valor() {
        return valor;
    }

    String sha256() {
        try {
            byte[] resumo = MessageDigest.getInstance("SHA-256").digest(valor.getBytes(StandardCharsets.US_ASCII));
            return HexFormat.of().formatHex(resumo);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Para a chave não ir parar em um log por engano. */
    @Override
    public String toString() {
        return "ChaveDeEnvio[oculta]";
    }
}
