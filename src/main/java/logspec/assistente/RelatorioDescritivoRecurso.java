package logspec.assistente;

import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.MediaType;
import java.util.UUID;
import logspec.erros.ProblemaHttp;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;
import org.jboss.resteasy.reactive.ResponseStatus;

/** Fica aqui, e não em {@code analise}, porque depende do modelo. */
@Path("/analises/{id}/relatorio-descritivo")
@Tag(name = "Assistente")
public class RelatorioDescritivoRecurso {

    private final Relatorios relatorios;

    RelatorioDescritivoRecurso(Relatorios relatorios) {
        this.relatorios = relatorios;
    }

    @POST
    @ResponseStatus(202)
    @Operation(operationId = "gerarRelatorioDescritivo", summary = "Começa a gerar o relatório da análise com o modelo",
            description = "Responde na hora: consulte o andamento. O modelo recebe os números do relatório compacto, e"
                    + " não as linhas do log. No fim, o texto é gravado na análise, no lugar do anterior")
    @APIResponse(responseCode = "202", description = "Em andamento", content = @Content(
            mediaType = MediaType.APPLICATION_JSON,
            schema = @Schema(implementation = Relatorios.AndamentoDoRelatorio.class)))
    @APIResponse(responseCode = "409",
            description = "Já há um em andamento, falta escolher o modelo ou a análise não está concluída",
            content = @Content(mediaType = ProblemaHttp.TIPO, schema = @Schema(implementation = ProblemaHttp.class)))
    public Relatorios.AndamentoDoRelatorio gerar(@PathParam("id") UUID id) {
        return relatorios.iniciar(id);
    }

    @GET
    @Operation(operationId = "obterAndamentoDoRelatorio", summary = "Andamento do relatório pedido ao modelo",
            description = "Fica em memória por 1 hora depois de pronto. O último relatório gravado sai na análise")
    public Relatorios.AndamentoDoRelatorio andamento(@PathParam("id") UUID id) {
        return relatorios.obter(id);
    }

    @DELETE
    @Operation(operationId = "cancelarRelatorioDescritivo", summary = "Cancela o relatório em andamento",
            description = "Fecha a conexão com o modelo. O relatório já gravado na análise continua lá")
    @APIResponse(responseCode = "204", description = "Cancelado, ou não havia nenhum")
    public void cancelar(@PathParam("id") UUID id) {
        relatorios.cancelar(id);
    }
}
