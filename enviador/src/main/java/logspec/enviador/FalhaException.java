package logspec.enviador;

/** Algo que impede o envio e que o usuário precisa saber. A mensagem é o que ele lê. */
final class FalhaException extends Exception {

    private static final long serialVersionUID = 1L;

    FalhaException(String mensagem) {
        super(mensagem);
    }

    FalhaException(String mensagem, Throwable causa) {
        super(mensagem, causa);
    }
}
