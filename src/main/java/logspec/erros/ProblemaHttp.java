package logspec.erros;

import java.util.List;

/**
 * Problem Details (RFC 9457).
 *
 * @param campo do pedido, quando o erro for de um só
 * @param erros só quando houver validação de regras
 */
public record ProblemaHttp(
        String type, String title, int status, String detail, String campo, List<ProblemaDeRegra> erros) {

    public static final String TIPO = "application/problem+json";
}
