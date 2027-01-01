package logspec.assistente;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import logspec.analise.ConsultaEventos.EventoParaRegra;
import logspec.analise.ConsultaEventos.EventoResumido;

/** Os eventos de uma {@link Origem}, para sugerir uma regra. Os ids seguem a ordem do log. */
interface FonteDeEventos {

    /** O conjunto em que a regra vai entrar. */
    UUID conjunto();

    /** @param eventos os que vão ser testados */
    LocalDate dataReferencia(List<EventoResumido> eventos);

    /** Na ordem do log. Os que não são desta origem não vêm. */
    List<EventoResumido> resumidos(Collection<Long> ids);

    /** As linhas como estão no log. */
    List<String> originais(Collection<Long> ids);

    /** Entrega todos os eventos dos processos, sem carregá-los de uma vez na memória. */
    void percorrer(Collection<String> processos, Consumer<EventoParaRegra> saida);

    /** O que dizer quando um evento pedido não vem. */
    String naoEncontrado();
}
