package logspec.motor.padrao;

/** O padrão não pode virar expressão regular. */
public class PadraoInvalidoException extends RuntimeException {

    public PadraoInvalidoException(String mensagem) {
        super(mensagem);
    }
}
