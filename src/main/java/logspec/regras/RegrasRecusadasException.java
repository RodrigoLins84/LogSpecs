package logspec.regras;

/** Regras que foram aceitas ao salvar, mas que a validação de hoje recusa. */
public class RegrasRecusadasException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public RegrasRecusadasException(String mensagem) {
        super(mensagem);
    }
}
