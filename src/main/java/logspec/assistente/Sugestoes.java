package logspec.assistente;

import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import logspec.continuo.PainelDeLogs;
import logspec.erros.ErroApi;
import org.jboss.logging.Logger;

/**
 * Sugestões em segundo plano: quem pediu recebe um id e pergunta até ficar pronta. Uma por vez, porque o modelo local só
 * atende bem um pedido. Ficam só na memória: nada vai para o banco.
 */
@ApplicationScoped
public class Sugestoes {

    static final Duration GUARDADA_POR = Duration.ofHours(1);
    private static final Logger LOG = Logger.getLogger(Sugestoes.class);

    public enum SituacaoDaSugestao {
        EM_ANDAMENTO,
        PRONTA,
        FALHOU
    }

    /**
     * @param analiseId de onde são as linhas; falta se forem de um log contínuo
     * @param logId de onde são as linhas; falta se forem de uma análise
     * @param de início do período pedido do log
     * @param ate fim do período pedido do log
     * @param tentativa a atual, a partir de 1
     * @param erro só quando falhou
     * @param sugestao só quando está pronta
     */
    public record Andamento(UUID id, UUID analiseId, UUID logId, LocalDateTime de, LocalDateTime ate,
            SituacaoDaSugestao situacao, int tentativa, int tentativas, String erro,
            Sugeridor.RegraSugerida sugestao) {

        static Andamento de(UUID id, Origem origem, SituacaoDaSugestao situacao, int tentativa, String erro,
                Sugeridor.RegraSugerida sugestao) {
            return switch (origem) {
                case Origem.DaAnalise(UUID analise) -> new Andamento(id, analise, null, null, null, situacao,
                        tentativa, Sugeridor.MAXIMO_DE_TENTATIVAS, erro, sugestao);
                case Origem.DoLog(UUID log, PainelDeLogs.Periodo periodo) -> new Andamento(id, null, log,
                        periodo.de(), periodo.ate(), situacao, tentativa, Sugeridor.MAXIMO_DE_TENTATIVAS, erro,
                        sugestao);
            };
        }
    }

    private final Sugeridor sugeridor;
    private final ClienteLmStudio cliente;
    private final ExecutorService thread =
            Executors.newSingleThreadExecutor(Thread.ofPlatform().name("sugestoes").daemon().factory());
    /** Protegido por {@code this}, na ordem de chegada. */
    private final Map<UUID, Tarefa> tarefas = new LinkedHashMap<>();

    Sugestoes(Sugeridor sugeridor, ClienteLmStudio cliente) {
        this.sugeridor = sugeridor;
        this.cliente = cliente;
    }

    @PreDestroy
    synchronized void encerrar() {
        tarefas.values().forEach(Tarefa::cancelar);
        thread.shutdownNow();
    }

    /** Antes de preparar o pedido, que lê o banco e os arquivos. */
    synchronized void exigirLivre() {
        if (tarefas.values().stream().anyMatch(t -> t.andamento.situacao() == SituacaoDaSugestao.EM_ANDAMENTO)) {
            throw ErroApi.conflito("Já há uma sugestão em andamento. Espere terminar ou cancele");
        }
    }

    synchronized Andamento iniciar(PedidoDeRegra pedido) {
        exigirLivre();
        tarefas.values().removeIf(t -> System.nanoTime() - t.fim > GUARDADA_POR.toNanos());
        Tarefa tarefa = new Tarefa(pedido);
        tarefas.put(tarefa.andamento.id(), tarefa);
        thread.execute(tarefa);
        return tarefa.andamento;
    }

    synchronized Andamento obter(UUID id) {
        Tarefa tarefa = tarefas.get(id);
        if (tarefa == null) {
            throw ErroApi.naoEncontrado("Esta sugestão não existe mais. Ela fica guardada por 1 hora e se perde se o"
                    + " logspec reiniciar");
        }
        return tarefa.andamento;
    }

    /** Fecha a conexão com o LM Studio, que para de gerar. Serve também para descartar uma sugestão pronta. */
    synchronized void cancelar(UUID id) {
        Tarefa tarefa = tarefas.remove(id);
        if (tarefa != null) {
            tarefa.cancelar();
        }
    }

    private final class Tarefa implements Runnable {

        private final PedidoDeRegra pedido;
        private volatile Andamento andamento;
        /** Quando terminou, em {@link System#nanoTime()}. */
        private volatile long fim = System.nanoTime();
        private boolean cancelada;
        private CompletableFuture<ClienteLmStudio.Resposta> espera;

        Tarefa(PedidoDeRegra pedido) {
            this.pedido = pedido;
            this.andamento = Andamento.de(UUID.randomUUID(), pedido.origem(), SituacaoDaSugestao.EM_ANDAMENTO, 1,
                    null, null);
        }

        @Override
        public void run() {
            try {
                Sugeridor.RegraSugerida pronta = sugeridor.sugerir(pedido, this::conversar,
                        n -> mudar(SituacaoDaSugestao.EM_ANDAMENTO, n, null, null));
                mudar(SituacaoDaSugestao.PRONTA, andamento.tentativa(), null, pronta);
            } catch (CancellationException e) {
                LOG.debug("Sugestão cancelada");
            } catch (ErroApi e) {
                mudar(SituacaoDaSugestao.FALHOU, andamento.tentativa(), e.getMessage(), null);
            } catch (RuntimeException e) {
                LOG.error("A sugestão de regra falhou", e);
                mudar(SituacaoDaSugestao.FALHOU, andamento.tentativa(),
                        "Erro inesperado ao montar a sugestão. O motivo está no registro do servidor", null);
            }
        }

        private void mudar(SituacaoDaSugestao situacao, int tentativa, String erro, Sugeridor.RegraSugerida pronta) {
            fim = System.nanoTime();
            andamento = Andamento.de(andamento.id(), pedido.origem(), situacao, tentativa, erro, pronta);
        }

        private ClienteLmStudio.Resposta conversar(List<ClienteLmStudio.Mensagem> conversa, int maximoDeTokens) {
            CompletableFuture<ClienteLmStudio.Resposta> pedida;
            synchronized (this) {
                if (cancelada) {
                    throw new CancellationException();
                }
                pedida = cliente.conversar(pedido.endereco(), pedido.modelo(), conversa, maximoDeTokens,
                        ConversaDeSugestao.SCHEMA).subscribeAsCompletionStage();
                espera = pedida;
            }
            try {
                return pedida.join();
            } catch (CompletionException e) {
                if (e.getCause() instanceof RuntimeException causa) {
                    throw causa;
                }
                throw e;
            }
        }

        synchronized void cancelar() {
            cancelada = true;
            if (espera != null) {
                espera.cancel(true);
            }
        }
    }
}
