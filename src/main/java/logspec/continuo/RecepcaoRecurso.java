package logspec.continuo;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import logspec.erros.ErroApi;
import logspec.erros.ProblemaHttp;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

/** Único endereço aberto para outras máquinas (ver {@link logspec.FiltroDeOrigem}). */
@Path("/recepcao")
@RequerChave
@Tag(name = "Recepção", description = "Usada pelo enviador, com Authorization: Bearer e a chave do log")
@APIResponse(responseCode = "401", description = "Chave ausente, errada ou trocada",
        content = @Content(mediaType = ProblemaHttp.TIPO, schema = @Schema(implementation = ProblemaHttp.class)))
public class RecepcaoRecurso {

    private final Recepcao recepcao;
    private final LogQueEnvia quemEnvia;
    private final FilaDeLogs fila;

    RecepcaoRecurso(Recepcao recepcao, LogQueEnvia quemEnvia, FilaDeLogs fila) {
        this.recepcao = recepcao;
        this.quemEnvia = quemEnvia;
        this.fila = fila;
    }

    /** @param marcador falta se o log ainda não recebeu nada */
    public record MarcadorAtual(Marcador marcador) {
    }

    /**
     * Problem Details com o ponto de onde continuar.
     *
     * @param marcador falta se o log ainda não recebeu nada
     */
    public record MarcadorDiferente(String type, String title, int status, String detail, Marcador marcador) {
    }

    @POST
    @Path("/paginas")
    @APIResponse(responseCode = "200", description = "Gravada. Traz o novo marcador",
            content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(implementation = MarcadorAtual.class)))
    @APIResponse(responseCode = "409", description = "O marcador anterior não é o gravado. Traz o atual",
            content = @Content(mediaType = ProblemaHttp.TIPO,
                    schema = @Schema(implementation = MarcadorDiferente.class)))
    @APIResponse(responseCode = "413", description = "Página com mais de 8 MB ou linha com mais de 1 MB",
            content = @Content(mediaType = ProblemaHttp.TIPO, schema = @Schema(implementation = ProblemaHttp.class)))
    @Operation(operationId = "receberPagina", summary = "Grava de 1 a 1.000 linhas de um log: ou todas, ou nenhuma")
    public MarcadorAtual receber(Pagina pagina) {
        if (pagina == null) {
            throw ErroApi.pedidoInvalido("Falta o corpo do pedido");
        }
        Recepcao.Recebida recebida = recepcao.receber(quemEnvia.chaveSha256(), pagina);
        fila.acordar(recebida.log());
        return new MarcadorAtual(recebida.marcador());
    }

    @GET
    @Path("/marcador")
    @APIResponse(responseCode = "200", description = "O marcador, se o log já recebeu algo",
            content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(implementation = MarcadorAtual.class)))
    @Operation(operationId = "consultarMarcador", summary = "Diz até onde o envio de um log chegou")
    public MarcadorAtual marcador() {
        return new MarcadorAtual(recepcao.marcador(quemEnvia.chaveSha256()));
    }

    @ServerExceptionMapper
    Response marcadorDiferente(Recepcao.MarcadorDiferenteException erro) {
        Response.Status conflito = Response.Status.CONFLICT;
        return Response.status(conflito).type(ProblemaHttp.TIPO).entity(new MarcadorDiferente("about:blank",
                conflito.getReasonPhrase(), conflito.getStatusCode(), erro.getMessage(), erro.atual())).build();
    }
}
