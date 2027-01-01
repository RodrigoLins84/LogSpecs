package logspec.assistente;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;
import logspec.analise.ConsultaEventos.EventoParaRegra;

/**
 * Tudo o que a sugestão precisa, já lido do banco e dos arquivos: durante a espera pelo modelo, só a contagem volta ao
 * banco.
 *
 * @param origem de onde são as linhas
 * @param conjunto as regras em que a sugestão entraria, já com o agrupamento novo, se houver
 * @param mensagens com que a regra precisa casar: em um grupo, só a da primeira linha
 * @param quando condições da regra
 * @param linhas originais, para o painel de teste
 * @param agrupamento o proposto para as linhas, ou nulo
 * @param errosDoGrupo problemas que não dependem do modelo
 */
record PedidoDeRegra(
        Origem origem,
        FonteDeEventos fonte,
        String endereco,
        String modelo,
        ObjectNode conjunto,
        List<EventoParaRegra> mensagens,
        Collection<Long> escolhidos,
        ObjectNode quando,
        List<String> linhas,
        ObjectNode agrupamento,
        List<String> errosDoGrupo) {

    Set<String> idsDeRegras() {
        return Set.copyOf(conjunto.withArray("regras").findValuesAsText("id"));
    }

    /** O grupo ainda não existe nos eventos gravados: a primeira linha de cada um está lá como um evento avulso. */
    UnaryOperator<EventoParaRegra> comoNoGrupo() {
        if (agrupamento == null) {
            return UnaryOperator.identity();
        }
        String id = agrupamento.get("id").asText();
        return e -> e.agrupamento() != null ? e
                : new EventoParaRegra(e.id(), e.processo(), e.cabecalhoInterno(), id, e.regra(), e.mensagem());
    }
}
