package logspec.assistente;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.function.UnaryOperator;
import logspec.analise.ConsultaEventos;
import logspec.analise.ConsultaEventos.EventoParaRegra;
import logspec.motor.modelo.Regra;
import logspec.motor.regra.AplicadorRegras;

/**
 * Quantos outros eventos da análise a regra também pega. Um número alto pode ser bom, se forem iguais aos escolhidos, ou
 * sinal de uma regra ampla demais.
 *
 * @param naoReconhecidos os que hoje nenhuma regra reconhece
 * @param reconhecidos os que outra regra reconheceu; ela continua vencendo se for testada antes
 */
record ContagemDeCapturas(long naoReconhecidos, long reconhecidos) {

    static final ContagemDeCapturas NENHUMA = new ContagemDeCapturas(0, 0);

    /** @param comoNoGrupo ajusta um evento avulso para ser testado como primeira linha de um grupo que ainda não existe */
    static ContagemDeCapturas contar(ConsultaEventos eventos, UUID analise, Regra regra, Collection<String> processos,
            Collection<Long> escolhidos, UnaryOperator<EventoParaRegra> comoNoGrupo) {
        AplicadorRegras sozinha = new AplicadorRegras(List.of(regra));
        long[] total = new long[2];
        eventos.percorrer(analise, processos, evento -> {
            if (!escolhidos.contains(evento.id()) && AvaliadorDeSugestao.casa(sozinha, comoNoGrupo.apply(evento))) {
                total[evento.regra() == null ? 0 : 1]++;
            }
        });
        return new ContagemDeCapturas(total[0], total[1]);
    }
}
