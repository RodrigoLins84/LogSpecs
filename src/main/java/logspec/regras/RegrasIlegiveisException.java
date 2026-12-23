package logspec.regras;

/** O JSON de regras não pôde ser lido. {@code caminho} aponta o campo, por exemplo {@code regras[2].padrao[1].nome}. */
public class RegrasIlegiveisException extends RuntimeException {

    private final String caminho;

    public RegrasIlegiveisException(String caminho, String mensagem, Throwable causa) {
        super(mensagem, causa);
        this.caminho = caminho;
    }

    /** Vazio quando o erro é do documento inteiro, como JSON malformado. */
    public String caminho() {
        return caminho;
    }
}
