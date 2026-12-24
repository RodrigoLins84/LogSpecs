package logspec.analise;

import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import javax.sql.DataSource;
import logspec.motor.Analisador;
import logspec.motor.ConjuntoRegrasCompilado;
import logspec.motor.leitura.FonteLinhas;
import logspec.motor.resultado.ResultadoAnalise;
import logspec.regras.ValidacaoRegras;
import org.jboss.logging.Logger;

/** Executa a análise mais antiga da fila. */
@ApplicationScoped
public class ExecutorAnalise {

    private static final Logger LOG = Logger.getLogger(ExecutorAnalise.class);

    private final EntityManager banco;
    private final DataSource conexoes;
    private final ArmazemArquivos armazem;
    private final ValidacaoRegras validacao = new ValidacaoRegras();

    ExecutorAnalise(EntityManager banco, DataSource conexoes, ArmazemArquivos armazem) {
        this.banco = banco;
        this.conexoes = conexoes;
        this.armazem = armazem;
    }

    private record Tarefa(UUID id, String regras, List<String> arquivos, LocalDate dataReferencia) {
    }

    private static final class AplicativoParando extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    /**
     * @param parando consultado a cada evento; se o aplicativo estiver parando, a análise fica como
     *     {@code PROCESSANDO} e vira {@code FALHOU} no próximo início
     * @return falso se a fila estava vazia
     */
    boolean processarProxima(BooleanSupplier parando) {
        Optional<Tarefa> proxima = QuarkusTransaction.requiringNew().call(this::pegar);
        proxima.ifPresent(tarefa -> {
            try {
                analisar(tarefa, parando);
            } catch (Exception | OutOfMemoryError | StackOverflowError e) {
                if (parando.getAsBoolean()) {
                    LOG.warnf("Análise %s interrompida: o aplicativo está parando", tarefa.id());
                    return;
                }
                LOG.errorf(e, "A análise %s falhou", tarefa.id());
                QuarkusTransaction.requiringNew().run(() -> falhar(tarefa.id(), motivo(e)));
            }
        });
        return proxima.isPresent();
    }

    private Optional<Tarefa> pegar() {
        return banco.createQuery("from AnaliseSalva where situacao = ?1 order by criadaEm, id", AnaliseSalva.class)
                .setParameter(1, Situacao.NA_FILA).setMaxResults(1).setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultStream().findFirst()
                .map(a -> {
                    a.situacao = Situacao.PROCESSANDO;
                    return new Tarefa(a.id, a.versao.regras, a.arquivos.stream().map(f -> f.caminho).toList(),
                            a.dataReferencia);
                });
    }

    private void analisar(Tarefa tarefa, BooleanSupplier parando) throws IOException, SQLException {
        ConjuntoRegrasCompilado regras = compilar(tarefa.regras());
        List<FonteLinhas> fontes = tarefa.arquivos().stream()
                .<FonteLinhas>map(caminho -> () -> armazem.abrir(caminho)).toList();
        try (GravadorResultado gravador = new GravadorResultado(conexoes, tarefa.id())) {
            ResultadoAnalise resultado = Analisador.analisar(regras, fontes, tarefa.dataReferencia(), evento -> {
                if (parando.getAsBoolean()) {
                    throw new AplicativoParando();
                }
                gravador.receber(evento);
            });
            gravador.concluir(resultado);
        }
    }

    /** Já foram validadas ao salvar, mas a validação pode ter ficado mais rígida desde então. */
    private ConjuntoRegrasCompilado compilar(String regras) {
        ValidacaoRegras.Resultado resultado = validacao.validar(regras);
        if (!resultado.valido()) {
            throw new RegrasRecusadas(resultado.problemas().getFirst().caminho() + ": "
                    + resultado.problemas().getFirst().mensagem());
        }
        return ConjuntoRegrasCompilado.compilar(resultado.conjunto());
    }

    private static final class RegrasRecusadas extends RuntimeException {
        private static final long serialVersionUID = 1L;

        RegrasRecusadas(String mensagem) {
            super(mensagem);
        }
    }

    private void falhar(UUID id, String motivo) {
        AnaliseSalva analise = banco.find(AnaliseSalva.class, id);
        analise.situacao = Situacao.FALHOU;
        analise.erro = motivo;
        analise.concluidaEm = Instant.now();
    }

    private static String motivo(Throwable e) {
        return switch (e) {
            case RegrasRecusadas r -> "As regras desta versão não são mais aceitas: " + r.getMessage();
            case NoSuchFileException n -> "Um dos arquivos enviados não está mais no disco";
            case IOException io -> "Falha ao ler os arquivos: " + io.getMessage();
            case OutOfMemoryError m -> "Faltou memória para a análise";
            default -> "Erro inesperado (" + e.getClass().getSimpleName() + "). Veja o log do aplicativo";
        };
    }
}
