package logspec.analise;

import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import java.util.List;
import java.util.UUID;
import logspec.erros.ErroApi;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/** Fica aqui, e não em {@code regras}, porque mede os eventos de uma análise. */
@Path("/api/regras/sugerir-heartbeat")
@Tag(name = "Regras")
public class SugestaoRecurso {

    private final Analises analises;
    private final ConsultaHeartbeats heartbeats;

    SugestaoRecurso(Analises analises, ConsultaHeartbeats heartbeats) {
        this.analises = analises;
        this.heartbeats = heartbeats;
    }

    /** @param chave campos que separam séries independentes, além do host; pode faltar */
    public record PedidoDeSugestao(
            @Schema(required = true) UUID analiseId, @Schema(required = true) String regra, List<String> chave) {
    }

    @POST
    @Operation(operationId = "sugerirHeartbeat",
            summary = "Intervalo e tolerância sugeridos para vigiar uma regra, medidos em uma análise")
    @APIResponse(responseCode = "409", description = "A análise não está concluída")
    @APIResponse(responseCode = "422", description = "A análise não tem repetições suficientes da regra")
    public ConsultaHeartbeats.Sugestao sugerir(PedidoDeSugestao pedido) {
        if (pedido == null || pedido.analiseId() == null || pedido.regra() == null) {
            throw ErroApi.pedidoInvalido("Informe \"analiseId\" e \"regra\"");
        }
        List<String> chave = pedido.chave() == null ? List.of() : pedido.chave();
        if (pedido.regra().indexOf('\0') >= 0
                || chave.stream().anyMatch(c -> c == null || c.indexOf('\0') >= 0)) {
            throw ErroApi.pedidoInvalido("\"regra\" e \"chave\" têm valores inválidos");
        }
        QuarkusTransaction.requiringNew().run(() -> analises.exigirConcluida(pedido.analiseId()));
        return heartbeats.sugerir(pedido.analiseId(), pedido.regra(), chave);
    }
}
