package logspec.analise;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.runtime.ShutdownEvent;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import org.jboss.logging.Logger;

/** Uma análise por vez, na ordem de chegada. A fila é a própria tabela, então sobrevive a um reinício. */
@ApplicationScoped
public class FilaAnalises {

    static final String INTERROMPIDA = "O aplicativo foi reiniciado durante a análise. Reprocesse para tentar de novo";

    private static final Logger LOG = Logger.getLogger(FilaAnalises.class);

    private final EntityManager banco;
    private final ExecutorAnalise executor;
    private final ExecutorService thread =
            Executors.newSingleThreadExecutor(Thread.ofPlatform().name("analises").daemon().factory());
    private volatile boolean parando;

    FilaAnalises(EntityManager banco, ExecutorAnalise executor) {
        this.banco = banco;
        this.executor = executor;
    }

    void iniciar(@Observes StartupEvent evento) {
        recuperar();
    }

    void parar(@Observes ShutdownEvent evento) throws InterruptedException {
        parando = true;
        thread.shutdown();
        thread.awaitTermination(10, TimeUnit.SECONDS);
    }

    /** Só no início, quando nenhuma análise está mesmo rodando. As que estavam na fila seguem nela. */
    void recuperar() {
        int interrompidas = QuarkusTransaction.requiringNew().call(() -> banco.createQuery("""
                update AnaliseSalva set situacao = ?1, erro = ?2, concluidaEm = ?3 where situacao = ?4""")
                .setParameter(1, Situacao.FALHOU).setParameter(2, INTERROMPIDA).setParameter(3, Instant.now())
                .setParameter(4, Situacao.PROCESSANDO).executeUpdate());
        if (interrompidas > 0) {
            LOG.warnf("%d análise(s) interrompida(s) pelo reinício", interrompidas);
        }
        acordar();
    }

    /** Chame depois de confirmar a transação que pôs a análise na fila. */
    void acordar() {
        try {
            thread.execute(this::esvaziar);
        } catch (RejectedExecutionException e) {
            LOG.info("O aplicativo está parando: a fila continua no próximo início");
        }
    }

    private void esvaziar() {
        try {
            while (!parando && executor.processarProxima(() -> parando)) {
                // segue até esvaziar a fila
            }
        } catch (RuntimeException e) {
            LOG.error("A fila de análises parou. Ela volta a andar no próximo envio ou reinício", e);
        }
    }
}
