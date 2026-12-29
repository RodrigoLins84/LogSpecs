package logspec.continuo;

import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.ext.Provider;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import logspec.erros.ErroApi;

/**
 * Confere a chave e o tamanho do pedido antes de o JSON ser interpretado: quem não tem uma chave não faz o servidor
 * guardar nada na memória.
 */
@Provider
@RequerChave
public class FiltroDaChave implements ContainerRequestFilter {

    static final int MAXIMO_PEDIDO = 8 * 1024 * 1024;

    private static final Pattern BEARER = Pattern.compile("Bearer +(\\S+)", Pattern.CASE_INSENSITIVE);

    private final Recepcao recepcao;
    private final LogQueEnvia quemEnvia;

    FiltroDaChave(Recepcao recepcao, LogQueEnvia quemEnvia) {
        this.recepcao = recepcao;
        this.quemEnvia = quemEnvia;
    }

    @Override
    public void filter(ContainerRequestContext pedido) throws IOException {
        String sha256 = Optional.ofNullable(pedido.getHeaderString(HttpHeaders.AUTHORIZATION))
                .map(BEARER::matcher).filter(Matcher::matches)
                .flatMap(m -> ChaveDeEnvio.ler(m.group(1)))
                .map(ChaveDeEnvio::sha256)
                .filter(recepcao::chaveExiste)
                .orElseThrow(Recepcao::chaveRecusada);
        quemEnvia.identificar(sha256);
        if (pedido.hasEntity()) {
            pedido.setEntityStream(new ByteArrayInputStream(lerCorpo(pedido)));
        }
    }

    private static byte[] lerCorpo(ContainerRequestContext pedido) throws IOException {
        // Sem Content-Length, só a leitura mostra o tamanho.
        byte[] corpo = pedido.getLength() > MAXIMO_PEDIDO ? null
                : pedido.getEntityStream().readNBytes(MAXIMO_PEDIDO + 1);
        if (corpo == null || corpo.length > MAXIMO_PEDIDO) {
            throw ErroApi.grandeDemais("A página passa de 8 MB. Envie menos linhas por vez");
        }
        return corpo;
    }
}
