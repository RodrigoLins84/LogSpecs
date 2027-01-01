package logspec.assistente;

import io.smallrye.mutiny.Uni;
import io.smallrye.mutiny.subscription.Cancellable;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import logspec.erros.ErroApi;
import logspec.relatorio.RelatorioDescritivo;
import org.jboss.logging.Logger;

/**
 * Relatórios do modelo em segundo plano: quem pediu pergunta pela análise até ficar pronto. Um por vez, porque o modelo
 * local só atende bem um pedido. O andamento fica só na memória; o relatório pronto é gravado na análise.
 */
@ApplicationScoped
public class Relatorios {

    private static final Duration GUARDADO_POR = Duration.ofHours(1);
    private static final Logger LOG = Logger.getLogger(Relatorios.class);

    public enum SituacaoDoRelatorio {
        /** Ninguém pediu, foi cancelado ou o servidor reiniciou. */
        NENHUM,
        EM_ANDAMENTO,
        PRONTO,
        FALHOU
    }

    /**
     * @param erro só quando falhou
     * @param relatorio só quando está pronto
     */
    public record AndamentoDoRelatorio(SituacaoDoRelatorio situacao, String erro, RelatorioDescritivo relatorio) {

        static final AndamentoDoRelatorio NENHUM = new AndamentoDoRelatorio(SituacaoDoRelatorio.NENHUM, null, null);
    }

    private final Relator relator;
    /** Por análise. Protegido por {@code this}. */
    private final Map<UUID, Tarefa> tarefas = new HashMap<>();

    Relatorios(Relator relator) {
        this.relator = relator;
    }

    @PreDestroy
    synchronized void encerrar() {
        tarefas.values().forEach(Tarefa::cancelar);
    }

    AndamentoDoRelatorio iniciar(UUID analise) {
        exigirLivre();
        // Lê o banco, e por isso fica fora do bloqueio.
        Uni<RelatorioDescritivo> escrita = relator.escrever(analise);
        synchronized (this) {
            exigirLivre();
            tarefas.values().removeIf(t -> System.nanoTime() - t.fim > GUARDADO_POR.toNanos());
            Tarefa tarefa = new Tarefa();
            tarefas.put(analise, tarefa);
            tarefa.comecar(escrita);
            return tarefa.andamento;
        }
    }

    private synchronized void exigirLivre() {
        if (tarefas.values().stream().anyMatch(t -> t.andamento.situacao() == SituacaoDoRelatorio.EM_ANDAMENTO)) {
            throw ErroApi.conflito("O modelo já está escrevendo um relatório. Espere terminar ou cancele");
        }
    }

    synchronized AndamentoDoRelatorio obter(UUID analise) {
        Tarefa tarefa = tarefas.get(analise);
        return tarefa == null ? AndamentoDoRelatorio.NENHUM : tarefa.andamento;
    }

    /** Fecha a conexão com o LM Studio, que para de gerar. O relatório gravado antes continua na análise. */
    synchronized void cancelar(UUID analise) {
        Tarefa tarefa = tarefas.remove(analise);
        if (tarefa != null) {
            tarefa.cancelar();
        }
    }

    private static final class Tarefa {

        private volatile AndamentoDoRelatorio andamento =
                new AndamentoDoRelatorio(SituacaoDoRelatorio.EM_ANDAMENTO, null, null);
        /** Quando terminou, em {@link System#nanoTime()}. */
        private volatile long fim = System.nanoTime();
        private Cancellable espera;

        void comecar(Uni<RelatorioDescritivo> escrita) {
            espera = escrita.subscribe().with(
                    pronto -> mudar(new AndamentoDoRelatorio(SituacaoDoRelatorio.PRONTO, null, pronto)),
                    this::falhar);
        }

        private void falhar(Throwable erro) {
            String mensagem;
            if (erro instanceof ErroApi) {
                mensagem = erro.getMessage();
            } else {
                LOG.error("O relatório do modelo falhou", erro);
                mensagem = "Erro inesperado ao gerar o relatório. O motivo está no registro do servidor";
            }
            mudar(new AndamentoDoRelatorio(SituacaoDoRelatorio.FALHOU, mensagem, null));
        }

        private void mudar(AndamentoDoRelatorio novo) {
            fim = System.nanoTime();
            andamento = novo;
        }

        void cancelar() {
            espera.cancel();
        }
    }
}
