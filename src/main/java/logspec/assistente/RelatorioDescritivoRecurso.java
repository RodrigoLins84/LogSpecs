package logspec.assistente;

import io.smallrye.common.annotation.Blocking;
import io.smallrye.mutiny.Uni;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.MediaType;
import java.util.UUID;
import logspec.erros.ProblemaHttp;
import logspec.relatorio.RelatorioDescritivo;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/** Fica aqui, e não em {@code analise}, porque depende do modelo. */
@Path("/analises/{id}/relatorio-descritivo")
@Tag(name = "Assistente")
public class RelatorioDescritivoRecurso {

    private final Relator relator;

    RelatorioDescritivoRecurso(Relator relator) {
        this.relator = relator;
    }

    @POST
    @Blocking
    @Operation(operationId = "gerarRelatorioDescritivo", summary = "Relatório da análise, escrito pelo modelo",
            description = "O modelo recebe os números do relatório compacto, e não as linhas do log. O texto é gravado"
                    + " na análise, no lugar do anterior")
    @APIResponse(responseCode = "200", description = "O relatório", content = @Content(
            mediaType = MediaType.APPLICATION_JSON, schema = @Schema(implementation = RelatorioDescritivo.class)))
    @APIResponse(responseCode = "409", description = "Falta escolher o modelo, ou a análise não está concluída",
            content = @Content(mediaType = ProblemaHttp.TIPO, schema = @Schema(implementation = ProblemaHttp.class)))
    @APIResponse(responseCode = "502", description = "Sem conexão, ou o LM Studio recusou o pedido",
            content = @Content(mediaType = ProblemaHttp.TIPO, schema = @Schema(implementation = ProblemaHttp.class)))
    @APIResponse(responseCode = "504", description = "O modelo passou do limite de tempo",
            content = @Content(mediaType = ProblemaHttp.TIPO, schema = @Schema(implementation = ProblemaHttp.class)))
    public Uni<RelatorioDescritivo> gerar(@PathParam("id") UUID id) {
        return relator.escrever(id);
    }
}
