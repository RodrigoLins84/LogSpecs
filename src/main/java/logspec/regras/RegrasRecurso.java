package logspec.regras;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.MediaType;
import java.time.LocalDate;
import java.util.List;
import logspec.erros.ErroApi;
import logspec.erros.ProblemaDeRegra;
import logspec.erros.ProblemaHttp;
import logspec.motor.modelo.Regra;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.RequestBody;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/** Validação e teste de regras, sem salvar nada. */
@Path("/regras")
@Tag(name = "Regras")
public class RegrasRecurso {

    static final int MAXIMO_DE_LINHAS = 500;

    private final ValidacaoRegras validacao = new ValidacaoRegras();

    /** @param valido verdadeiro se só houver avisos */
    public record Validacao(boolean valido, List<ProblemaDeRegra> problemas) {
    }

    /**
     * @param regra id da regra em edição, para saber se ela casa com eventos que outra venceu; pode faltar
     * @param dataReferencia limite para descobrir o ano dos horários sem ano; se faltar, vale hoje
     */
    public record PedidoDeTeste(
            @Schema(implementation = Object.class, required = true) JsonNode regras,
            @Schema(required = true, maxItems = MAXIMO_DE_LINHAS) List<String> linhas,
            String regra,
            LocalDate dataReferencia) {
    }

    /** O texto chega sem interpretar, para que JSON malformado também seja um problema com explicação. */
    @POST
    @Path("/validar")
    @Consumes(MediaType.APPLICATION_JSON)
    @Operation(operationId = "validarRegras", summary = "Valida um conjunto de regras",
            description = "Responde 200 mesmo quando há erros: eles são o resultado")
    public Validacao validar(@RequestBody(required = true, content = @Content(mediaType = MediaType.APPLICATION_JSON,
            schema = @Schema(implementation = Object.class))) String regras) {
        ValidacaoRegras.Resultado resultado = validacao.validar(regras == null ? "" : regras);
        return new Validacao(resultado.valido(), resultado.problemas().stream().map(ProblemaDeRegra::de).toList());
    }

    @POST
    @Path("/testar")
    @APIResponse(responseCode = "200", description = "Eventos e destaques",
            content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(implementation = TestadorRegras.Teste.class)))
    @Operation(operationId = "testarRegras", summary = "Aplica regras a até 500 linhas de log")
    @APIResponse(responseCode = "400", description = "Regras com erros, em erros[], ou linhas demais",
            content = @Content(mediaType = ProblemaHttp.TIPO, schema = @Schema(implementation = ProblemaHttp.class)))
    public TestadorRegras.Teste testar(PedidoDeTeste pedido) {
        if (pedido == null || pedido.regras() == null || pedido.regras().isNull() || pedido.linhas() == null) {
            throw ErroApi.pedidoInvalido("Informe \"regras\" e \"linhas\"");
        }
        if (pedido.linhas().size() > MAXIMO_DE_LINHAS) {
            throw ErroApi.pedidoInvalido("O teste aceita no máximo " + MAXIMO_DE_LINHAS + " linhas");
        }
        if (pedido.linhas().stream().anyMatch(l -> l == null || l.indexOf('\n') >= 0)) {
            throw ErroApi.pedidoInvalido("Cada item de \"linhas\" precisa ser uma linha só");
        }
        ValidacaoRegras.Resultado regras = validacao.validar(pedido.regras().toString());
        if (!regras.valido()) {
            throw ErroApi.regrasInvalidas(regras.problemas());
        }
        Regra regra = pedido.regra() == null ? null : regras.conjunto().regras().stream()
                .filter(r -> r.id().equals(pedido.regra())).findFirst()
                .orElseThrow(() -> ErroApi.pedidoInvalido("Não existe a regra \"" + pedido.regra() + "\""));
        LocalDate data = pedido.dataReferencia() == null ? LocalDate.now() : pedido.dataReferencia();
        return TestadorRegras.testar(regras.conjunto(), pedido.linhas(), data, regra);
    }
}
