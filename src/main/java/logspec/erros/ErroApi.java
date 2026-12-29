package logspec.erros;

import java.util.List;
import logspec.motor.validacao.Problema;

/** Erro que a API mostra ao usuário, com a situação HTTP e uma explicação em português. */
public class ErroApi extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final int situacao;
    private final String campo;
    private final transient List<Problema> problemas;

    private ErroApi(int situacao, String mensagem, String campo, List<Problema> problemas) {
        super(mensagem);
        this.situacao = situacao;
        this.campo = campo;
        this.problemas = List.copyOf(problemas);
    }

    public static ErroApi pedidoInvalido(String mensagem) {
        return new ErroApi(400, mensagem, null, List.of());
    }

    /** @param campo do pedido, para a tela apontar */
    public static ErroApi campoInvalido(String campo, String mensagem) {
        return new ErroApi(400, mensagem, campo, List.of());
    }

    /** O valor do campo já é de outro cadastro. */
    public static ErroApi campoRepetido(String campo, String mensagem) {
        return new ErroApi(409, mensagem, campo, List.of());
    }

    public static ErroApi regrasInvalidas(List<Problema> problemas) {
        return new ErroApi(400, "As regras têm erros", null, problemas);
    }

    public static ErroApi naoAutorizado(String mensagem) {
        return new ErroApi(401, mensagem, null, List.of());
    }

    public static ErroApi naoEncontrado(String mensagem) {
        return new ErroApi(404, mensagem, null, List.of());
    }

    public static ErroApi conflito(String mensagem) {
        return new ErroApi(409, mensagem, null, List.of());
    }

    public static ErroApi grandeDemais(String mensagem) {
        return new ErroApi(413, mensagem, null, List.of());
    }

    public static ErroApi semResposta(String mensagem) {
        return new ErroApi(422, mensagem, null, List.of());
    }

    /** O LM Studio não respondeu ou respondeu algo que não serve. */
    public static ErroApi falhaNoAssistente(String mensagem) {
        return new ErroApi(502, mensagem, null, List.of());
    }

    public static ErroApi assistenteDemorou(String mensagem) {
        return new ErroApi(504, mensagem, null, List.of());
    }

    public int situacao() {
        return situacao;
    }

    /** @return nulo se o erro não for de um campo só */
    public String campo() {
        return campo;
    }

    public List<Problema> problemas() {
        return problemas;
    }
}
