package logspec.assistente;

import io.smallrye.common.annotation.Blocking;
import io.smallrye.mutiny.Uni;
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

/** Conexão com o LM Studio e o que se pede a ele. Se o navegador desistir, o pedido ao modelo também é desfeito. */
@Path("/assistente")
@Tag(name = "Assistente")
public class AssistenteRecurso {

    private final Configuracoes configuracoes;
    private final ClienteLmStudio cliente;
    private final Explicador explicador;
    private final PreparadorDeSugestao preparador;
    private final Sugestoes sugestoes;

    AssistenteRecurso(Configuracoes configuracoes, ClienteLmStudio cliente, Explicador explicador,
            PreparadorDeSugestao preparador, Sugestoes sugestoes) {
        this.configuracoes = configuracoes;
        this.cliente = cliente;
        this.explicador = explicador;
        this.preparador = preparador;
        this.sugestoes = sugestoes;
    }

    /** @param modelos ids, na ordem do LM Studio, sem os que só geram embeddings */
    public record Modelos(List<String> modelos) {
    }

    @GET
    @Path("/configuracao")
    @Operation(operationId = "obterConfiguracaoDoAssistente", summary = "Endereço do LM Studio e modelo escolhido")
    public Configuracoes.Configuracao configuracao() {
        return configuracoes.ler();
    }

    @PUT
    @Path("/configuracao")
    @Operation(operationId = "gravarConfiguracaoDoAssistente", summary = "Grava o endereço e o modelo",
            description = "Não testa a conexão: o LM Studio pode estar desligado agora")
    @APIResponse(responseCode = "200", description = "O que foi gravado", content = @Content(
            mediaType = MediaType.APPLICATION_JSON,
            schema = @Schema(implementation = Configuracoes.Configuracao.class)))
    @APIResponse(responseCode = "400", description = "Endereço inválido",
            content = @Content(mediaType = ProblemaHttp.TIPO, schema = @Schema(implementation = ProblemaHttp.class)))
    public Configuracoes.Configuracao gravar(Configuracoes.Configuracao nova) {
        return configuracoes.gravar(nova);
    }

    @GET
    @Path("/modelos")
    @Blocking
    @Operation(operationId = "listarModelos",
            summary = "Modelos do LM Studio no endereço gravado. Serve de teste de conexão")
    @APIResponse(responseCode = "200", description = "Os modelos", content = @Content(
            mediaType = MediaType.APPLICATION_JSON, schema = @Schema(implementation = Modelos.class)))
    @APIResponse(responseCode = "502", description = "Sem conexão, ou não é o LM Studio que responde",
            content = @Content(mediaType = ProblemaHttp.TIPO, schema = @Schema(implementation = ProblemaHttp.class)))
    @APIResponse(responseCode = "504", description = "O LM Studio demorou demais",
            content = @Content(mediaType = ProblemaHttp.TIPO, schema = @Schema(implementation = ProblemaHttp.class)))
    public Uni<Modelos> modelos() {
        return cliente.modelos(configuracoes.ler().endereco()).map(Modelos::new);
    }

    @POST
    @Path("/explicar")
    @Blocking
    @Operation(operationId = "explicarEventos", summary = "Explicação de até 40 eventos, escrita pelo modelo",
            description = "O modelo recebe o processo e as linhas, sem host nem horário. Nada é gravado")
    @APIResponse(responseCode = "200", description = "A explicação", content = @Content(
            mediaType = MediaType.APPLICATION_JSON, schema = @Schema(implementation = Explicador.Explicacao.class)))
    @APIResponse(responseCode = "409", description = "Falta escolher o modelo, ou a análise não está concluída",
            content = @Content(mediaType = ProblemaHttp.TIPO, schema = @Schema(implementation = ProblemaHttp.class)))
    @APIResponse(responseCode = "502", description = "Sem conexão, ou o LM Studio recusou o pedido",
            content = @Content(mediaType = ProblemaHttp.TIPO, schema = @Schema(implementation = ProblemaHttp.class)))
    @APIResponse(responseCode = "504", description = "O modelo passou do limite de tempo",
            content = @Content(mediaType = ProblemaHttp.TIPO, schema = @Schema(implementation = ProblemaHttp.class)))
    public Uni<Explicador.Explicacao> explicar(Explicador.PedidoDeExplicacao pedido) {
        return explicador.explicar(pedido);
    }

    @POST
    @Path("/sugestoes")
    @ResponseStatus(202)
    @Operation(operationId = "sugerirRegra", summary = "Começa a sugerir uma regra para as mensagens escolhidas",
            description = "Responde na hora: consulte o andamento pelo id. O modelo recebe só as mensagens, e nada é"
                    + " gravado")
    @APIResponse(responseCode = "202", description = "Em andamento", content = @Content(
            mediaType = MediaType.APPLICATION_JSON, schema = @Schema(implementation = Sugestoes.Andamento.class)))
    @APIResponse(responseCode = "409",
            description = "Já há uma em andamento, falta escolher o modelo ou a análise não está concluída",
            content = @Content(mediaType = ProblemaHttp.TIPO, schema = @Schema(implementation = ProblemaHttp.class)))
    public Sugestoes.Andamento sugerir(PreparadorDeSugestao.PedidoDeSugestaoDeRegra pedido) {
        sugestoes.exigirLivre();
        return sugestoes.iniciar(preparador.preparar(pedido));
    }

    @GET
    @Path("/sugestoes/{id}")
    @Operation(operationId = "obterSugestao", summary = "Andamento de uma sugestão e, no fim, a regra sugerida",
            description = "Fica em memória por 1 hora depois de pronta")
    public Sugestoes.Andamento sugestao(@PathParam("id") UUID id) {
        return sugestoes.obter(id);
    }

    @DELETE
    @Path("/sugestoes/{id}")
    @Operation(operationId = "cancelarSugestao", summary = "Cancela ou descarta uma sugestão",
            description = "Se o modelo ainda estiver escrevendo, a conexão com ele é fechada")
    @APIResponse(responseCode = "204", description = "Cancelada, ou já não existia")
    public void cancelar(@PathParam("id") UUID id) {
        sugestoes.cancelar(id);
    }
}
