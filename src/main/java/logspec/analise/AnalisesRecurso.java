package logspec.analise;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.MediaType;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import logspec.Parametros;
import logspec.erros.ErroApi;
import logspec.erros.ProblemaHttp;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;
import org.jboss.resteasy.reactive.ResponseStatus;
import org.jboss.resteasy.reactive.RestForm;
import org.jboss.resteasy.reactive.multipart.FileUpload;

@Path("/analises")
@Tag(name = "Análises")
public class AnalisesRecurso {

    private final Analises analises;

    AnalisesRecurso(Analises analises) {
        this.analises = analises;
    }

    /** Envio em {@code multipart/form-data}. */
    public static class Envio {

        @RestForm("arquivos")
        @Schema(description = "Do mais antigo para o mais novo. Até 200 MB cada, em texto ou .gz", required = true)
        public List<FileUpload> arquivos;

        @RestForm
        @Schema(description = "Id da versão das regras", format = "uuid", required = true)
        public String versaoRegrasId;

        @RestForm
        @Schema(description = "AAAA-MM-DD. Limite para descobrir o ano dos horários sem ano", format = "date",
                required = true)
        public String dataReferencia;
    }

    /** @param dataReferencia se faltar, vale a da análise original */
    public record Reprocessamento(@Schema(required = true) UUID versaoRegrasId, LocalDate dataReferencia) {
    }

    @POST
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @ResponseStatus(202)
    @APIResponse(responseCode = "202", description = "Na fila",
            content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(implementation = Analises.Analise.class)))
    @Operation(operationId = "enviarAnalise", summary = "Envia arquivos e põe a análise na fila")
    @APIResponse(responseCode = "413", description = "Arquivo grande demais, inclusive depois de descompactado",
            content = @Content(mediaType = ProblemaHttp.TIPO, schema = @Schema(implementation = ProblemaHttp.class)))
    public Analises.Analise enviar(Envio envio) throws IOException {
        if (envio.arquivos == null || envio.arquivos.isEmpty()) {
            throw ErroApi.pedidoInvalido("Envie ao menos um arquivo, no campo \"arquivos\"");
        }
        UUID versao = Parametros.uuid("versaoRegrasId", envio.versaoRegrasId);
        LocalDate data = Parametros.data("dataReferencia", envio.dataReferencia);
        return analises.obter(analises.enviar(
                envio.arquivos.stream().map(a -> new Analises.Enviado(a.fileName(), a.uploadedFile())).toList(),
                versao, data));
    }

    @GET
    @Operation(operationId = "listarAnalises", summary = "Lista as análises, da mais nova para a mais antiga")
    public List<Analises.Analise> listar() {
        return analises.listar();
    }

    @GET
    @Path("/{id}")
    @Operation(operationId = "obterAnalise", summary = "Situação de uma análise")
    public Analises.Analise obter(@PathParam("id") UUID id) {
        return analises.obter(id);
    }

    @DELETE
    @Path("/{id}")
    @Operation(operationId = "excluirAnalise", summary = "Exclui a análise e os arquivos que só ela usa")
    @APIResponse(responseCode = "204", description = "Excluída")
    @APIResponse(responseCode = "409", description = "A análise está em processamento",
            content = @Content(mediaType = ProblemaHttp.TIPO, schema = @Schema(implementation = ProblemaHttp.class)))
    public void excluir(@PathParam("id") UUID id) {
        analises.excluir(id);
    }

    @POST
    @Path("/{id}/reprocessar")
    @ResponseStatus(202)
    @APIResponse(responseCode = "202", description = "Na fila",
            content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(implementation = Analises.Analise.class)))
    @Operation(operationId = "reprocessarAnalise",
            summary = "Cria uma análise nova dos mesmos arquivos, com outra versão das regras")
    public Analises.Analise reprocessar(@PathParam("id") UUID id, Reprocessamento pedido) {
        if (pedido == null || pedido.versaoRegrasId() == null) {
            throw ErroApi.pedidoInvalido("Falta o campo \"versaoRegrasId\"");
        }
        return analises.obter(analises.reprocessar(id, pedido.versaoRegrasId(), pedido.dataReferencia()));
    }
}
