package logspec;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.vertx.http.runtime.filters.Filters;
import io.vertx.core.http.HttpHeaders;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.core.net.SocketAddress;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.regex.Pattern;
import logspec.erros.ProblemaHttp;

/**
 * O aplicativo não tem login. Se ele escutar na rede, outras máquinas só alcançam a recepção de logs, que exige chave;
 * o resto, incluindo a interface, só responde a quem acessa por {@code localhost}.
 */
@ApplicationScoped
public class FiltroDeOrigem {

    /** Antes de todos os outros filtros e rotas. */
    private static final int PRIORIDADE = 10_000;
    /** O caminho como veio no pedido. Sem "%", ".." ou "//", não há como ele levar a outro lugar. */
    private static final Pattern ABERTO = Pattern.compile("/api/recepcao/[a-z]+");

    private final String recusa;

    FiltroDeOrigem(ObjectMapper json) throws JsonProcessingException {
        recusa = json.writeValueAsString(new ProblemaHttp("about:blank", "Forbidden", 403,
                "De outra máquina, só a recepção de logs é aceita", null, null));
    }

    void registrar(@Observes Filters filtros) {
        filtros.register(this::filtrar, PRIORIDADE);
    }

    private void filtrar(RoutingContext contexto) {
        HttpServerRequest pedido = contexto.request();
        String caminho = pedido.path();
        // O endereço da conexão, e não o de X-Forwarded-For, que quem pede escolhe.
        if (daPropriaMaquina(pedido.connection().remoteAddress())
                || caminho != null && ABERTO.matcher(caminho).matches()) {
            contexto.next();
            return;
        }
        contexto.response().setStatusCode(403).putHeader(HttpHeaders.CONTENT_TYPE, ProblemaHttp.TIPO).end(recusa);
    }

    private static boolean daPropriaMaquina(SocketAddress origem) {
        String endereco = origem == null ? null : origem.hostAddress();
        try {
            // É sempre um endereço numérico, então não há consulta de DNS.
            return endereco != null && InetAddress.getByName(endereco).isLoopbackAddress();
        } catch (UnknownHostException e) {
            return false;
        }
    }
}
