package logspec.regras;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.MediaType;
import java.util.List;
import java.util.UUID;
import logspec.erros.ErroApi;
import logspec.erros.ProblemaHttp;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;
import org.jboss.resteasy.reactive.ResponseStatus;

@Path("/api/conjuntos")
@Tag(name = "Conjuntos de regras")
public class ConjuntosRecurso {

    private final ConjuntosDeRegras conjuntos;

    ConjuntosRecurso(ConjuntosDeRegras conjuntos) {
        this.conjuntos = conjuntos;
    }

    /** @param layout posições dos blocos no editor; pode faltar */
    public record NovoConjunto(
            @Schema(implementation = Object.class, required = true) JsonNode regras,
            @Schema(implementation = Object.class) JsonNode layout,
            String comentario) {
    }

    /** @param versaoBase número da versão em que a edição começou */
    public record NovaVersao(
            @Schema(required = true) Integer versaoBase,
            @Schema(implementation = Object.class, required = true) JsonNode regras,
            @Schema(implementation = Object.class) JsonNode layout,
            String comentario) {
    }

    @GET
    @Operation(operationId = "listarConjuntos", summary = "Lista os conjuntos, com a versão atual de cada um")
    public List<ConjuntosDeRegras.Conjunto> listar() {
        return conjuntos.listar();
    }

    @POST
    @ResponseStatus(201)
    @APIResponse(responseCode = "201", description = "A versão 1",
            content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(implementation = ConjuntosDeRegras.Versao.class)))
    @Operation(operationId = "criarConjunto", summary = "Cria um conjunto com a versão 1",
            description = "O nome do conjunto é o campo \"nome\" das regras")
    @APIResponse(responseCode = "409", description = "Já existe um conjunto com esse nome",
            content = @Content(mediaType = ProblemaHttp.TIPO, schema = @Schema(implementation = ProblemaHttp.class)))
    public ConjuntosDeRegras.Versao criar(NovoConjunto pedido) {
        exigir(pedido);
        return conjuntos.criar(
                new ConjuntosDeRegras.Conteudo(pedido.regras(), pedido.layout(), pedido.comentario()));
    }

    @GET
    @Path("/{id}/versoes")
    @Operation(operationId = "listarVersoes", summary = "Histórico de versões, da mais nova para a mais antiga")
    public List<ConjuntosDeRegras.ResumoVersao> versoes(@PathParam("id") UUID id) {
        return conjuntos.versoes(id);
    }

    @GET
    @Path("/{id}/versoes/{numero}")
    @Operation(operationId = "obterVersao", summary = "Uma versão, com as regras")
    public ConjuntosDeRegras.Versao versao(@PathParam("id") UUID id, @PathParam("numero") int numero) {
        return conjuntos.versao(id, numero);
    }

    @POST
    @Path("/{id}/versoes")
    @ResponseStatus(201)
    @APIResponse(responseCode = "201", description = "A versão nova",
            content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(implementation = ConjuntosDeRegras.Versao.class)))
    @Operation(operationId = "salvarVersao", summary = "Salva uma nova versão",
            description = "Se o campo \"nome\" das regras mudar, o conjunto é renomeado")
    @APIResponse(responseCode = "409", description = "versaoBase não é a versão atual, ou o nome já existe",
            content = @Content(mediaType = ProblemaHttp.TIPO, schema = @Schema(implementation = ProblemaHttp.class)))
    public ConjuntosDeRegras.Versao salvar(@PathParam("id") UUID id, NovaVersao pedido) {
        exigir(pedido);
        if (pedido.versaoBase() == null) {
            throw ErroApi.pedidoInvalido("Falta o campo \"versaoBase\"");
        }
        return conjuntos.salvar(id, pedido.versaoBase(),
                new ConjuntosDeRegras.Conteudo(pedido.regras(), pedido.layout(), pedido.comentario()));
    }

    private static void exigir(Object pedido) {
        if (pedido == null) {
            throw ErroApi.pedidoInvalido("Falta o corpo do pedido");
        }
    }
}
