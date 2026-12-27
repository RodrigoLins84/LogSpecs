package logspec.erros;

import java.util.List;
import logspec.motor.validacao.Problema;

/** Erro que a API mostra ao usuário, com a situação HTTP e uma explicação em português. */
public class ErroApi extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final int situacao;
    private final transient List<Problema> problemas;

    private ErroApi(int situacao, String mensagem, List<Problema> problemas) {
        super(mensagem);
        this.situacao = situacao;
        this.problemas = List.copyOf(problemas);
    }

    public static ErroApi pedidoInvalido(String mensagem) {
        return new ErroApi(400, mensagem, List.of());
    }

    public static ErroApi regrasInvalidas(List<Problema> problemas) {
        return new ErroApi(400, "As regras têm erros", problemas);
    }

    public static ErroApi naoEncontrado(String mensagem) {
        return new ErroApi(404, mensagem, List.of());
    }

    public static ErroApi conflito(String mensagem) {
        return new ErroApi(409, mensagem, List.of());
    }

    public static ErroApi grandeDemais(String mensagem) {
        return new ErroApi(413, mensagem, List.of());
    }

    public static ErroApi semResposta(String mensagem) {
        return new ErroApi(422, mensagem, List.of());
    }

    /** O LM Studio não respondeu ou respondeu algo que não serve. */
    public static ErroApi falhaNoAssistente(String mensagem) {
        return new ErroApi(502, mensagem, List.of());
    }

    public static ErroApi assistenteDemorou(String mensagem) {
        return new ErroApi(504, mensagem, List.of());
    }

    public int situacao() {
        return situacao;
    }

    public List<Problema> problemas() {
        return problemas;
    }
}
