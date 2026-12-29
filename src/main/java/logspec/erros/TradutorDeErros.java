package logspec.erros;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import java.util.List;
import java.util.stream.Collectors;
import org.jboss.logging.Logger;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

/** Transforma as exceções da API em Problem Details. */
public class TradutorDeErros {

    private static final Logger LOG = Logger.getLogger(TradutorDeErros.class);

    @ServerExceptionMapper
    Response erroApi(ErroApi erro) {
        List<ProblemaDeRegra> erros = erro.problemas().stream().map(ProblemaDeRegra::de).toList();
        return resposta(erro.situacao(), erro.getMessage(), erro.campo(), erros.isEmpty() ? null : erros);
    }

    @ServerExceptionMapper
    Response json(JsonProcessingException erro) {
        return resposta(400, "JSON inválido: " + erro.getOriginalMessage());
    }

    /** Sem isto, vale o tradutor do Quarkus, que não usa Problem Details. */
    @ServerExceptionMapper
    Response campo(MismatchedInputException erro) {
        String caminho = erro.getPath().stream()
                .map(p -> p.getFieldName() == null ? "[" + p.getIndex() + "]" : p.getFieldName())
                .collect(Collectors.joining("."));
        return resposta(400, erro instanceof UnrecognizedPropertyException
                ? "Campo desconhecido: " + caminho
                : "Valor ausente ou inválido no pedido" + (caminho.isEmpty() ? "" : ": " + caminho));
    }

    @ServerExceptionMapper
    Response http(WebApplicationException erro) {
        if (erro.getCause() instanceof MismatchedInputException campo) {
            return campo(campo);
        }
        if (erro.getCause() instanceof JsonProcessingException json) {
            return json(json);
        }
        return resposta(erro.getResponse().getStatus(), null);
    }

    /** O detalhe fica só no log do aplicativo. */
    @ServerExceptionMapper
    Response inesperado(Throwable erro) {
        LOG.error("Erro inesperado na API", erro);
        return resposta(500, "Erro inesperado. Veja o log do aplicativo");
    }

    private static Response resposta(int situacao, String detalhe) {
        return resposta(situacao, detalhe, null, null);
    }

    private static Response resposta(int situacao, String detalhe, String campo, List<ProblemaDeRegra> erros) {
        Response.Status conhecida = Response.Status.fromStatusCode(situacao);
        String titulo = situacao == 422 ? "Unprocessable Content"
                : conhecida == null ? "Erro " + situacao : conhecida.getReasonPhrase();
        return Response.status(situacao).type(ProblemaHttp.TIPO)
                .entity(new ProblemaHttp("about:blank", titulo, situacao, detalhe, campo, erros)).build();
    }
}
