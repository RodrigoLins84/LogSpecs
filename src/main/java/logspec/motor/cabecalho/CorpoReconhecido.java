package logspec.motor.cabecalho;

import java.util.Map;
import logspec.motor.modelo.Severidade;

/**
 * Corpo separado em cabeçalho interno e mensagem.
 *
 * @param cabecalho id do cabeçalho interno, ou nulo se nenhum casou
 * @param campos variáveis do cabeçalho interno
 * @param nivel nível como está no log, ou nulo
 * @param severidade severidade do nível, ou nula se o nível não estiver na tabela
 * @param mensagem o que sobra depois do cabeçalho interno
 */
public record CorpoReconhecido(
        String cabecalho,
        Map<String, String> campos,
        String nivel,
        Severidade severidade,
        String mensagem) {
}
