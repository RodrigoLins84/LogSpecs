package logspec.continuo;

import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.MediaType;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import logspec.Parametros;
import logspec.erros.ErroApi;
import logspec.erros.ProblemaHttp;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;
import org.jboss.resteasy.reactive.ResponseHeader;
import org.jboss.resteasy.reactive.ResponseStatus;
import org.jboss.resteasy.reactive.RestQuery;

@Path("/logs")
@Tag(name = "Logs das máquinas")
public class LogsRecurso {

    private final LogsDeMaquina logs;
    private final PainelDeLogs painel;
    private final Reprocessamento reprocessamento;

    LogsRecurso(LogsDeMaquina logs, PainelDeLogs painel, Reprocessamento reprocessamento) {
        this.logs = logs;
        this.painel = painel;
        this.reprocessamento = reprocessamento;
    }

    @GET
    @Operation(operationId = "listarLogs", summary = "Lista os logs cadastrados, em ordem alfabética")
    public List<LogsDeMaquina.LogDeMaquina> listar() {
        return logs.listar();
    }

    /** @param periodo dos horários guardados; falta se o log ainda não recebeu nada */
    public record ResumoDoLog(LogsDeMaquina.LogDeMaquina log, PainelDeLogs.PeriodoGuardado periodo,
            PainelDeLogs.ContagemDeLinhas linhas) {
    }

    @GET
    @Path("/resumo")
    @Operation(operationId = "resumirLogs",
            summary = "Os logs em ordem alfabética, com o período guardado e quantas linhas há em cada situação")
    public List<ResumoDoLog> resumir() {
        return logs.listar().stream()
                .map(l -> new ResumoDoLog(l, painel.periodo(l.id()), painel.contar(l.id()))).toList();
    }

    /** @param periodo dos horários guardados; falta se o log ainda não recebeu nada */
    public record LogComPeriodo(LogsDeMaquina.LogDeMaquina log, PainelDeLogs.PeriodoGuardado periodo) {
    }

    @GET
    @Path("/{id}")
    @Operation(operationId = "obterLog", summary = "Um log e o período guardado")
    public LogComPeriodo obter(@PathParam("id") UUID id) {
        return new LogComPeriodo(logs.obter(id), painel.periodo(id));
    }

    @GET
    @Path("/{id}/contagem")
    @Operation(operationId = "contarLinhasDoLog", summary = "Quantas linhas de um período há em cada situação",
            description = "O período pode ter qualquer tamanho")
    public PainelDeLogs.ContagemDeLinhas contar(@PathParam("id") UUID id,
            @RestQuery @Parameter(description = "Horário do log, inclusive", required = true,
                    schema = @Schema(implementation = LocalDateTime.class)) String de,
            @RestQuery @Parameter(description = "Horário do log, inclusive", required = true,
                    schema = @Schema(implementation = LocalDateTime.class)) String ate) {
        PainelDeLogs.Periodo periodo = periodo(de, ate);
        logs.obter(id);
        return painel.contar(id, periodo);
    }

    @GET
    @Path("/{id}/linhas")
    @Operation(operationId = "listarLinhasDoLog", summary = "Linhas de até 24 horas de um log, na ordem de chegada",
            description = "Os filtros se somam. situacao pode se repetir: vale qualquer uma delas")
    public PainelDeLogs.PaginaDeLinhas linhas(@PathParam("id") UUID id,
            @RestQuery @Parameter(description = "Horário do log, inclusive", required = true,
                    schema = @Schema(implementation = LocalDateTime.class)) String de,
            @RestQuery @Parameter(description = "Horário do log, inclusive. No máximo 24 horas depois de \"de\"",
                    required = true, schema = @Schema(implementation = LocalDateTime.class)) String ate,
            @RestQuery @Parameter(schema = @Schema(type = SchemaType.ARRAY, implementation = SituacaoDaLinha.class))
            List<String> situacao,
            @RestQuery @Parameter(description = "Trecho da linha original, sem diferenciar maiúsculas") String texto,
            @RestQuery @Parameter(description = "A partir de 0",
                    schema = @Schema(type = SchemaType.INTEGER, defaultValue = "0")) String pagina,
            @RestQuery @Parameter(description = "De 1 a 500",
                    schema = @Schema(type = SchemaType.INTEGER, defaultValue = "200")) String tamanho) {
        PainelDeLogs.Periodo periodo = periodo(de, ate);
        if (Duration.between(periodo.de(), periodo.ate()).compareTo(PainelDeLogs.MAXIMO_POR_PAGINA) > 0) {
            throw ErroApi.campoInvalido("ate", "Peça no máximo 24 horas de linhas por vez");
        }
        List<SituacaoDaLinha> situacoes = situacao == null ? List.of()
                : situacao.stream().map(LogsRecurso::situacao).toList();
        int numero = Parametros.inteiro("pagina", pagina, 0, 0, Integer.MAX_VALUE);
        int quantidade = Parametros.inteiro("tamanho", tamanho, 200, 1, 500);
        String trecho = Parametros.texto("texto", texto);
        logs.obter(id);
        return painel.linhas(id, periodo, situacoes, trecho, numero, quantidade);
    }

    @GET
    @Path("/{id}/linhas/{numero}")
    @Operation(operationId = "obterLinhaDoLog", summary = "Uma linha inteira e o evento dela, com as linhas do grupo")
    public PainelDeLogs.LinhaDetalhada linha(@PathParam("id") UUID id, @PathParam("numero") long numero) {
        return painel.linha(id, numero).orElseThrow(() -> ErroApi.naoEncontrado("Linha não encontrada"));
    }

    private static PainelDeLogs.Periodo periodo(String de, String ate) {
        LocalDateTime inicio = Parametros.horario("de", de);
        LocalDateTime fim = Parametros.horario("ate", ate);
        if (inicio == null) {
            throw ErroApi.campoInvalido("de", "Informe o início do período");
        }
        if (fim == null) {
            throw ErroApi.campoInvalido("ate", "Informe o fim do período");
        }
        Campos.ano("de", inicio);
        Campos.ano("ate", fim);
        if (fim.isBefore(inicio)) {
            throw ErroApi.campoInvalido("ate", "O fim do período não pode ser antes do início");
        }
        return new PainelDeLogs.Periodo(inicio, fim);
    }

    private static SituacaoDaLinha situacao(String valor) {
        try {
            return SituacaoDaLinha.valueOf(valor);
        } catch (IllegalArgumentException e) {
            throw ErroApi.pedidoInvalido("Situação desconhecida: " + valor);
        }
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
