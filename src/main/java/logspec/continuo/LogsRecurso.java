package logspec.continuo;

import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.MediaType;
import java.util.List;
import java.util.UUID;
import logspec.erros.ProblemaHttp;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;
import org.jboss.resteasy.reactive.ResponseHeader;
import org.jboss.resteasy.reactive.ResponseStatus;

@Path("/logs")
@Tag(name = "Logs das máquinas")
public class LogsRecurso {

    private final LogsDeMaquina logs;
    private final Reprocessamento reprocessamento;

    LogsRecurso(LogsDeMaquina logs, Reprocessamento reprocessamento) {
        this.logs = logs;
        this.reprocessamento = reprocessamento;
    }

    @GET
    @Operation(operationId = "listarLogs", summary = "Lista os logs cadastrados, em ordem alfabética")
    public List<LogsDeMaquina.LogDeMaquina> listar() {
        return logs.listar();
    }

    @POST
    @ResponseStatus(201)
    @ResponseHeader(name = "Cache-Control", value = "no-store")
    @APIResponse(responseCode = "201", description = "O log e a chave de envio, que não aparece de novo",
            content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(implementation = LogsDeMaquina.LogComChave.class)))
    @Operation(operationId = "criarLog", summary = "Cadastra o log de uma máquina")
    @APIResponse(responseCode = "409", description = "A máquina já tem um log com esse nome",
            content = @Content(mediaType = ProblemaHttp.TIPO, schema = @Schema(implementation = ProblemaHttp.class)))
    public LogsDeMaquina.LogComChave criar(LogsDeMaquina.DadosDoLog pedido) {
        return logs.criar(pedido);
    }

    @PUT
    @Path("/{id}")
    @APIResponse(responseCode = "200", description = "O log alterado",
            content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(implementation = LogsDeMaquina.LogDeMaquina.class)))
    @Operation(operationId = "alterarLog", summary = "Altera o cadastro de um log. A chave continua a mesma")
    @APIResponse(responseCode = "409", description = "A máquina já tem um log com esse nome",
            content = @Content(mediaType = ProblemaHttp.TIPO, schema = @Schema(implementation = ProblemaHttp.class)))
    public LogsDeMaquina.LogDeMaquina alterar(@PathParam("id") UUID id, LogsDeMaquina.DadosDoLog pedido) {
        return logs.alterar(id, pedido);
    }

    @DELETE
    @Path("/{id}")
    @APIResponse(responseCode = "204", description = "Excluído")
    @Operation(operationId = "excluirLog", summary = "Exclui um log, com tudo o que a máquina enviou")
    public void excluir(@PathParam("id") UUID id) {
        logs.excluir(id);
    }

    @POST
    @Path("/{id}/chave")
    @ResponseStatus(200)
    @ResponseHeader(name = "Cache-Control", value = "no-store")
    @APIResponse(responseCode = "200", description = "A chave nova, que não aparece de novo",
            content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(implementation = LogsDeMaquina.LogComChave.class)))
    @Operation(operationId = "trocarChaveDoLog", summary = "Troca a chave de envio. A antiga deixa de valer na hora")
    public LogsDeMaquina.LogComChave trocarChave(@PathParam("id") UUID id) {
        return logs.trocarChave(id);
    }

    @POST
    @Path("/{id}/reprocessamento")
    @ResponseStatus(202)
    @APIResponse(responseCode = "202", description = "O período alargado e quantas linhas voltaram para a fila",
            content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(implementation = Reprocessamento.PeriodoReprocessado.class)))
    @Operation(operationId = "reprocessarPeriodo",
            summary = "Apaga os eventos de um período e aplica de novo as regras, na versão mais nova")
    public Reprocessamento.PeriodoReprocessado reprocessar(@PathParam("id") UUID id,
            Reprocessamento.PeriodoPedido pedido) {
        return reprocessamento.reprocessar(id, pedido);
    }
}
