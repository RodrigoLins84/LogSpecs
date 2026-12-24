package logspec.erros;

import java.util.List;

/** Problem Details (RFC 9457). {@code erros} só aparece quando houver validação de regras. */
public record ProblemaHttp(String type, String title, int status, String detail, List<ProblemaDeRegra> erros) {

    public static final String TIPO = "application/problem+json";
}
