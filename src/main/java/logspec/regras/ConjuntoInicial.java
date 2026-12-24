package logspec.regras;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import org.jboss.logging.Logger;

/** No primeiro uso, sem nenhum conjunto no banco, cria o de {@code examples/orangepi.regras.json}. */
@ApplicationScoped
public class ConjuntoInicial {

    private static final Logger LOG = Logger.getLogger(ConjuntoInicial.class);
    private static final String ARQUIVO = "/examples/orangepi.regras.json";

    private final ConjuntosDeRegras conjuntos;
    private final ObjectMapper json;

    ConjuntoInicial(ConjuntosDeRegras conjuntos, ObjectMapper json) {
        this.conjuntos = conjuntos;
        this.json = json;
    }

    void carregar(@Observes StartupEvent evento) {
        if (!conjuntos.vazio()) {
            return;
        }
        try (InputStream entrada = ConjuntoInicial.class.getResourceAsStream(ARQUIVO)) {
            if (entrada == null) {
                throw new IllegalStateException("O conjunto de exemplo não está no classpath: " + ARQUIVO);
            }
            ConjuntosDeRegras.Versao criada = conjuntos.criar(
                    new ConjuntosDeRegras.Conteudo(json.readTree(entrada), null, "Exemplo carregado no primeiro uso"));
            LOG.infof("Conjunto de exemplo criado: %s", criada.conjuntoId());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
