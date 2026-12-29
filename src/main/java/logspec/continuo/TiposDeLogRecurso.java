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
import org.jboss.resteasy.reactive.ResponseStatus;

@Path("/tipos-de-log")
@Tag(name = "Tipos de log")
public class TiposDeLogRecurso {

    private final TiposDeLog tipos;

    TiposDeLogRecurso(TiposDeLog tipos) {
        this.tipos = tipos;
    }

    @GET
    @Operation(operationId = "listarTiposDeLog", summary = "Lista os tipos de log, em ordem alfabética")
    public List<TiposDeLog.TipoDeLog> listar() {
        return tipos.listar();
    }

    @POST
    @ResponseStatus(201)
    @APIResponse(responseCode = "201", description = "O tipo criado",
            content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(implementation = TiposDeLog.TipoDeLog.class)))
    @Operation(operationId = "criarTipoDeLog", summary = "Cria um tipo de log")
    @APIResponse(responseCode = "409", description = "Já existe um tipo com esse nome",
            content = @Content(mediaType = ProblemaHttp.TIPO, schema = @Schema(implementation = ProblemaHttp.class)))
    public TiposDeLog.TipoDeLog criar(TiposDeLog.DadosDoTipo pedido) {
        return tipos.criar(pedido);
    }

    @PUT
    @Path("/{id}")
    @APIResponse(responseCode = "200", description = "O tipo alterado",
            content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(implementation = TiposDeLog.TipoDeLog.class)))
    @Operation(operationId = "alterarTipoDeLog", summary = "Altera um tipo de log")
    @APIResponse(responseCode = "409", description = "Já existe um tipo com esse nome",
            content = @Content(mediaType = ProblemaHttp.TIPO, schema = @Schema(implementation = ProblemaHttp.class)))
    public TiposDeLog.TipoDeLog alterar(@PathParam("id") UUID id, TiposDeLog.DadosDoTipo pedido) {
        return tipos.alterar(id, pedido);
    }

    @DELETE
    @Path("/{id}")
    @APIResponse(responseCode = "204", description = "Excluído")
    @Operation(operationId = "excluirTipoDeLog", summary = "Exclui um tipo de log que nenhum log usa")
    @APIResponse(responseCode = "409", description = "Há logs com este tipo; o detalhe diz quais",
            content = @Content(mediaType = ProblemaHttp.TIPO, schema = @Schema(implementation = ProblemaHttp.class)))
    public void excluir(@PathParam("id") UUID id) {
        tipos.excluir(id);
    }
}
