package logspec.assistente;

import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import logspec.analise.Analises;
import logspec.analise.ConsultaEventos;
import logspec.analise.ConsultaEventos.EventoParaRegra;
import logspec.analise.ConsultaEventos.EventoResumido;
import logspec.analise.ConsultaLinhas;
import logspec.continuo.EventosDoLog;
import logspec.continuo.PainelDeLogs;

/** Abre a {@link FonteDeEventos} de uma origem. */
@ApplicationScoped
public class FontesDeEventos {

    private final Analises analises;
    private final ConsultaEventos eventos;
    private final ConsultaLinhas linhas;
    private final EventosDoLog doLog;

    FontesDeEventos(Analises analises, ConsultaEventos eventos, ConsultaLinhas linhas, EventosDoLog doLog) {
        this.analises = analises;
        this.eventos = eventos;
        this.linhas = linhas;
        this.doLog = doLog;
    }

    /** Recusa uma análise não concluída e uma origem que não existe. */
    FonteDeEventos abrir(Origem origem) {
        return switch (origem) {
            case Origem.DaAnalise(UUID id) -> QuarkusTransaction.requiringNew().call(() -> {
                var analise = analises.exigirConcluida(id);
                return new DaAnalise(id, analise.versao.conjunto.id,
                        analise.arquivos.stream().map(a -> a.caminho).toList(), analise.dataReferencia);
            });
            case Origem.DoLog(UUID id, PainelDeLogs.Periodo periodo) -> new DoLog(id, periodo, doLog.conjunto(id));
        };
    }

    private final class DaAnalise implements FonteDeEventos {

        private final UUID id;
        private final UUID conjunto;
        private final List<String> caminhos;
        private final LocalDate dataReferencia;

        DaAnalise(UUID id, UUID conjunto, List<String> caminhos, LocalDate dataReferencia) {
            this.id = id;
            this.conjunto = conjunto;
            this.caminhos = caminhos;
            this.dataReferencia = dataReferencia;
        }

        @Override
        public UUID conjunto() {
            return conjunto;
        }

        @Override
        public LocalDate dataReferencia(List<EventoResumido> escolhidos) {
            return dataReferencia;
        }

        @Override
        public List<EventoResumido> resumidos(Collection<Long> ids) {
            return eventos.resumidos(id, ids);
        }

        @Override
        public List<String> originais(Collection<Long> ids) {
            return linhas.dosEventos(id, caminhos, ids);
        }

        @Override
        public void percorrer(Collection<String> processos, Consumer<EventoParaRegra> saida) {
            eventos.percorrer(id, processos, saida);
        }

        @Override
        public String naoEncontrado() {
            return "Evento não encontrado nesta análise";
        }
    }

    private final class DoLog implements FonteDeEventos {

        private final UUID id;
        private final PainelDeLogs.Periodo periodo;
        private final UUID conjunto;

        DoLog(UUID id, PainelDeLogs.Periodo periodo, UUID conjunto) {
            this.id = id;
            this.periodo = periodo;
            this.conjunto = conjunto;
        }

        @Override
        public UUID conjunto() {
            return conjunto;
        }

        /** As linhas do syslog não trazem o ano, mas o log contínuo já o decidiu. */
        @Override
        public LocalDate dataReferencia(List<EventoResumido> escolhidos) {
            return escolhidos.getLast().ocorridoEm().toLocalDate();
        }

        @Override
        public List<EventoResumido> resumidos(Collection<Long> ids) {
            return doLog.resumidos(id, ids);
        }

        @Override
        public List<String> originais(Collection<Long> ids) {
            return doLog.originais(id, ids);
        }

        @Override
        public void percorrer(Collection<String> processos, Consumer<EventoParaRegra> saida) {
            doLog.percorrer(id, periodo, processos, saida);
        }

        @Override
        public String naoEncontrado() {
            return EventosDoLog.LINHAS_MUDARAM;
        }
    }
}
