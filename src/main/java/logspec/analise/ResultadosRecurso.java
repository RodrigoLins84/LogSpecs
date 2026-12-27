package logspec.analise;

import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.persistence.EntityManager;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import logspec.erros.ErroApi;
import logspec.erros.ProblemaHttp;
import logspec.motor.modelo.Severidade;
import logspec.relatorio.RelatorioCompacto;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;
import org.jboss.resteasy.reactive.RestQuery;

/** Resultado de uma análise concluída. Antes disso, responde 409. */
@Path("/analises/{id}")
@Tag(name = "Resultados")
public class ResultadosRecurso {

    private static final int TAMANHO_PADRAO = 50;
    private static final int TAMANHO_MAXIMO = 200;

    private final Analises analises;
    private final EntityManager banco;
    private final ConsultaEventos eventos;
    private final ConsultaHeartbeats heartbeats;
    private final ConsultaLinhas linhas;

    ResultadosRecurso(Analises analises, EntityManager banco, ConsultaEventos eventos,
            ConsultaHeartbeats heartbeats, ConsultaLinhas linhas) {
        this.analises = analises;
        this.banco = banco;
        this.eventos = eventos;
        this.heartbeats = heartbeats;
        this.linhas = linhas;
    }

    @GET
    @Path("/eventos")
    @Operation(operationId = "listarEventos", summary = "Página de eventos, em ordem de horário",
            description = "Os filtros se somam. severidade pode se repetir: vale qualquer uma delas")
    public ConsultaEventos.Pagina eventos(@PathParam("id") UUID id,
            @RestQuery @Parameter(schema = @Schema(type = SchemaType.ARRAY, implementation = Severidade.class))
            List<String> severidade,
            @RestQuery String categoria,
            @RestQuery String regra,
            @RestQuery String processo,
            @RestQuery @Parameter(description = "Horário do log, inclusive",
                    schema = @Schema(implementation = LocalDateTime.class)) String de,
            @RestQuery @Parameter(description = "Horário do log, inclusive",
                    schema = @Schema(implementation = LocalDateTime.class)) String ate,
            @RestQuery @Parameter(description = "Trecho de qualquer linha do evento, sem diferenciar maiúsculas")
            String texto,
            @RestQuery @Parameter(description = "Só os que nenhuma regra reconheceu",
                    schema = @Schema(type = SchemaType.BOOLEAN)) String naoReconhecidos,
            @RestQuery @Parameter(description = "A partir de 0",
                    schema = @Schema(type = SchemaType.INTEGER, defaultValue = "0")) String pagina,
            @RestQuery @Parameter(description = "De 1 a 200",
                    schema = @Schema(type = SchemaType.INTEGER, defaultValue = "50")) String tamanho) {
        ConsultaEventos.Filtro filtro = new ConsultaEventos.Filtro(
                severidade == null ? List.of() : severidade.stream().map(ResultadosRecurso::severidade).toList(),
                semNulo("categoria", categoria), semNulo("regra", regra), semNulo("processo", processo),
                Parametros.horario("de", de), Parametros.horario("ate", ate), semNulo("texto", texto),
                Parametros.logico("naoReconhecidos", naoReconhecidos));
        int numero = Parametros.inteiro("pagina", pagina, 0, 0, Integer.MAX_VALUE);
        int quantidade = Parametros.inteiro("tamanho", tamanho, TAMANHO_PADRAO, 1, TAMANHO_MAXIMO);
        concluida(id, a -> null);
        return eventos.pagina(id, filtro, numero, quantidade);
    }

    @GET
    @Path("/eventos/{eventoId}")
    @Operation(operationId = "obterEvento", summary = "Um evento, com todas as linhas do grupo")
    public ConsultaEventos.EventoDetalhado evento(@PathParam("id") UUID id, @PathParam("eventoId") long evento) {
        return eventos.detalhe(id, evento).orElseThrow(() -> ErroApi.naoEncontrado("Evento não encontrado"));
    }

    @GET
    @Path("/eventos/{eventoId}/vizinhos")
    @Operation(operationId = "listarVizinhos",
            summary = "Eventos próximos com o mesmo host, processo e PID, na ordem do log",
            description = "Até 10 antes e 99 depois, com o próprio evento. Serve para escolher as linhas de um grupo")
    public List<ConsultaEventos.EventoResumido> vizinhos(@PathParam("id") UUID id,
            @PathParam("eventoId") long evento) {
        concluida(id, a -> null);
        List<ConsultaEventos.EventoResumido> vizinhos = eventos.vizinhos(id, evento);
        if (vizinhos.isEmpty()) {
            throw ErroApi.naoEncontrado("Evento não encontrado");
        }
        return vizinhos;
    }

    @GET
    @Path("/linhas")
    @Operation(operationId = "obterLinhas", summary = "Linhas originais dos primeiros eventos, para testar regras",
            description = "Como estão no arquivo enviado, até 500, na ordem do log. Os filtros se somam")
    public ConsultaLinhas.LinhasOriginais linhas(@PathParam("id") UUID id,
            @RestQuery @Parameter(description = "Trecho de qualquer linha do evento, sem diferenciar maiúsculas")
            String texto,
            @RestQuery @Parameter(description = "Só os eventos que nenhuma regra reconheceu",
                    schema = @Schema(type = SchemaType.BOOLEAN)) String naoReconhecidos) {
        ConsultaEventos.Filtro filtro = new ConsultaEventos.Filtro(List.of(), null, null, null, null, null,
                semNulo("texto", texto), Parametros.logico("naoReconhecidos", naoReconhecidos));
        List<String> caminhos = concluida(id, a -> a.arquivos.stream().map(f -> f.caminho).toList());
        return linhas.buscar(id, caminhos, filtro);
    }

    @GET
    @Path("/nao-reconhecidos")
    @Operation(operationId = "listarNaoReconhecidos",
            summary = "Mensagens que nenhuma regra reconheceu, agrupadas, da mais frequente para a menos",
            description = "Ficam juntas as do mesmo processo que só diferem nos números, trocados por #")
    public ConsultaEventos.PaginaDeMensagens naoReconhecidos(@PathParam("id") UUID id,
            @RestQuery @Parameter(description = "A partir de 0",
                    schema = @Schema(type = SchemaType.INTEGER, defaultValue = "0")) String pagina,
            @RestQuery @Parameter(description = "De 1 a 200",
                    schema = @Schema(type = SchemaType.INTEGER, defaultValue = "50")) String tamanho) {
        int numero = Parametros.inteiro("pagina", pagina, 0, 0, Integer.MAX_VALUE);
        int quantidade = Parametros.inteiro("tamanho", tamanho, TAMANHO_PADRAO, 1, TAMANHO_MAXIMO);
        concluida(id, a -> null);
        return eventos.naoReconhecidos(id, numero, quantidade);
    }

    @GET
    @Path("/comparacao")
    @Operation(operationId = "compararAnalises",
            summary = "Não reconhecidos que saíram e entraram em relação a outra análise dos mesmos arquivos")
    @APIResponse(responseCode = "200", description = "A comparação", content = @Content(
            mediaType = MediaType.APPLICATION_JSON,
            schema = @Schema(implementation = ConsultaEventos.Comparacao.class)))
    @APIResponse(responseCode = "422", description = "As análises não têm os mesmos arquivos",
            content = @Content(mediaType = ProblemaHttp.TIPO, schema = @Schema(implementation = ProblemaHttp.class)))
    public ConsultaEventos.Comparacao comparacao(@PathParam("id") UUID id,
            @RestQuery @Parameter(description = "Id da análise anterior", required = true,
                    schema = @Schema(implementation = UUID.class)) String com) {
        UUID anterior = Parametros.uuid("com", com);
        if (!conteudos(id).equals(conteudos(anterior))) {
            throw ErroApi.semResposta("Só dá para comparar análises dos mesmos arquivos, na mesma ordem");
        }
        return eventos.comparar(anterior, id);
    }

    private List<String> conteudos(UUID id) {
        return concluida(id, a -> a.arquivos.stream().map(f -> f.sha256).toList());
    }

    @GET
    @Path("/relatorio")
    @Produces({MediaType.APPLICATION_JSON, MediaType.TEXT_PLAIN})
    @Operation(operationId = "obterRelatorio", summary = "Relatório compacto, em JSON ou em texto")
    @APIResponse(responseCode = "200", description = "O relatório", content = {
        @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(implementation = RelatorioCompacto.class)),
        @Content(mediaType = MediaType.TEXT_PLAIN, schema = @Schema(implementation = String.class))})
    public Response relatorio(@PathParam("id") UUID id,
            @RestQuery @Parameter(schema = @Schema(enumeration = {"json", "texto"}, defaultValue = "json"))
            String formato) {
        boolean texto = "texto".equals(formato);
        if (!texto && formato != null && !formato.equals("json")) {
            throw ErroApi.pedidoInvalido("\"formato\" precisa ser json ou texto");
        }
        String coluna = texto ? "relatorio_texto" : "cast(relatorio as text)";
        String relatorio = concluida(id, a -> (String) banco
                .createNativeQuery("select " + coluna + " from analise where id = ?1")
                .setParameter(1, id).getSingleResult());
        return Response.ok(relatorio, (texto ? MediaType.TEXT_PLAIN : MediaType.APPLICATION_JSON) + ";charset=UTF-8")
                .build();
    }

    @GET
    @Path("/heartbeats")
    @Operation(operationId = "obterHeartbeats", summary = "Séries e falhas dos heartbeats, para a linha do tempo",
            description = "Entre a primeira e a última ocorrência, a série está normal fora das falhas")
    public ConsultaHeartbeats.LinhaDoTempo heartbeats(@PathParam("id") UUID id) {
        record Dados(String regras, LocalDateTime inicio, LocalDateTime fim) {
        }
        Dados dados = concluida(id, a -> new Dados(a.versao.regras, a.inicioLog, a.fimLog));
        return heartbeats.linhaDoTempo(id, dados.regras(), dados.inicio(), dados.fim());
    }

    private <T> T concluida(UUID id, Function<AnaliseSalva, T> uso) {
        return QuarkusTransaction.requiringNew().call(() -> uso.apply(analises.exigirConcluida(id)));
    }

    private static Severidade severidade(String valor) {
        try {
            return Severidade.valueOf(valor);
        } catch (IllegalArgumentException e) {
            throw ErroApi.pedidoInvalido("Severidade desconhecida: " + valor);
        }
    }

    /** O PostgreSQL recusa esse caractere, e nenhum evento o tem. */
    private static String semNulo(String nome, String valor) {
        if (valor != null && valor.indexOf('\0') >= 0) {
            throw ErroApi.pedidoInvalido("\"" + nome + "\" não pode ter o caractere nulo");
        }
        return valor;
    }
}
