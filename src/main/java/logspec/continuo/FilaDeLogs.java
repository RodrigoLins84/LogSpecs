package logspec.continuo;

import io.quarkus.runtime.ShutdownEvent;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

/**
 * Processa um log por vez, em segundo plano. O que falta processar está no banco, então nada se perde em um reinício:
 * a primeira verificação, logo ao iniciar, encontra os logs que ficaram para trás.
 */
@ApplicationScoped
public class FilaDeLogs {

    private static final Logger LOG = Logger.getLogger(FilaDeLogs.class);

    private final Processador processador;
    private final boolean emSegundoPlano;
    private final Duration intervalo;
    private final ScheduledExecutorService thread = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().name("log-continuo").daemon().factory());
    /** Os que já esperam a vez, para várias páginas seguidas não encherem a fila. */
    private final Set<UUID> esperando = ConcurrentHashMap.newKeySet();
    /** O último erro de cada log, para não repetir a mesma mensagem a cada verificação. Só a thread da fila usa. */
    private final Map<UUID, String> erros = new HashMap<>();
    private volatile boolean parando;

    FilaDeLogs(Processador processador,
            @ConfigProperty(name = "logspec.continuo.em-segundo-plano") boolean emSegundoPlano,
            @ConfigProperty(name = "logspec.continuo.verificar-a-cada") Duration intervalo) {
        this.processador = processador;
        this.emSegundoPlano = emSegundoPlano;
        this.intervalo = intervalo;
    }

    void iniciar(@Observes StartupEvent evento) {
        if (emSegundoPlano) {
            thread.scheduleWithFixedDelay(this::verificar, 0, intervalo.toMillis(), TimeUnit.MILLISECONDS);
        }
    }

    void parar(@Observes ShutdownEvent evento) throws InterruptedException {
        parando = true;
        thread.shutdown();
        thread.awaitTermination(10, TimeUnit.SECONDS);
    }

    /** Chame depois de confirmar a transação que deixou linhas para processar. */
    void acordar(UUID log) {
        if (!emSegundoPlano || !esperando.add(log)) {
            return;
        }
        try {
            thread.execute(() -> {
                esperando.remove(log);
                processar(log);
            });
        } catch (RejectedExecutionException e) {
            LOG.info("O aplicativo está parando: o processamento continua no próximo início");
        }
    }

    /** Fecha os grupos dos logs parados e tenta de novo o que falhou. Uma exceção aqui cancelaria as próximas. */
    private void verificar() {
        try {
            for (UUID log : processador.comPendentes()) {
                processar(log);
            }
        } catch (RuntimeException e) {
            LOG.error("Falha ao procurar logs com linhas pendentes", e);
        }
    }

    private void processar(UUID log) {
        try {
            while (!parando && processador.processarLote(log, () -> parando)) {
                // segue até não haver mais o que fazer
            }
            erros.remove(log);
        } catch (Exception | OutOfMemoryError | StackOverflowError e) {
            if (parando) {
                LOG.warnf("Processamento do log %s interrompido: continua no próximo início", log);
            } else if (!e.toString().equals(erros.put(log, e.toString()))) {
                LOG.errorf(e, "O processamento do log %s falhou. As linhas continuam pendentes, e há uma nova "
                        + "tentativa a cada %d s", log, intervalo.toSeconds());
            }
        }
    }
}
