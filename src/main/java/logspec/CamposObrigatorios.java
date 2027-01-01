package logspec;

import io.quarkus.smallrye.openapi.OpenApiFilter;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.eclipse.microprofile.openapi.OASFilter;
import org.eclipse.microprofile.openapi.models.OpenAPI;
import org.eclipse.microprofile.openapi.models.media.Schema;

/**
 * Marca no OpenAPI os campos que uma resposta sempre traz: todos, menos os de {@link #PODEM_FALTAR}. Sem isso, o
 * cliente TypeScript teria todos os campos como opcionais. Os pedidos já dizem os seus com {@code required}.
 */
@OpenApiFilter(OpenApiFilter.RunStage.BUILD)
public class CamposObrigatorios implements OASFilter {

    /** Campos que podem ser nulos. A API não escreve campos nulos (ver {@link ConfiguracaoJson}). */
    static final Map<String, Set<String>> PODEM_FALTAR = Map.ofEntries(
            Map.entry("Analise", Set.of("erro", "inicioLog", "fimLog", "concluidaEm", "totais", "porSeveridade",
                    "relatorioDescritivo")),
            Map.entry("Andamento", Set.of("analiseId", "logId", "de", "ate", "erro", "sugestao")),
            Map.entry("AndamentoDoRelatorio", Set.of("erro", "relatorio")),
            Map.entry("Configuracao", Set.of("modelo")),
            Map.entry("EventoProximo", Set.of("nomeDaRegra")),
            Map.entry("EventoResumido", Set.of("pid", "cabecalhoInterno", "agrupamento", "regra")),
            Map.entry("EventoTestado", Set.of("cabecalhoInterno", "agrupamento", "regra", "regraTestada")),
            Map.entry("Grupo", Set.of("arquivo", "regra", "fechamento")),
            Map.entry("EventoDaLinha", Set.of("pid", "cabecalhoInterno", "agrupamento", "regra")),
            Map.entry("LinhaDetalhada", Set.of("evento")),
            Map.entry("LinhaDoPainel", Set.of("severidade")),
            Map.entry("LinhaDoTempo", Set.of("inicioLog", "fimLog")),
            Map.entry("LogComPeriodo", Set.of("periodo")),
            Map.entry("LogDeMaquina", Set.of("ultimoRecebimento")),
            Map.entry("MarcadorAtual", Set.of("marcador")),
            Map.entry("MarcadorDiferente", Set.of("marcador")),
            Map.entry("NaoReconhecido", Set.of("arquivo")),
            Map.entry("PeriodoReprocessado", Set.of("de", "ate")),
            Map.entry("ProblemaHttp", Set.of("detail", "campo", "erros")),
            Map.entry("RegraSugerida", Set.of("agrupamento")),
            Map.entry("RelatorioCompacto", Set.of("periodo", "cortados")),
            Map.entry("ResumoDoLog", Set.of("periodo")),
            Map.entry("ResumoVersao", Set.of("comentario")),
            Map.entry("TipoDeLog", Set.of("descricao")),
            Map.entry("Versao", Set.of("comentario", "layout", "avisos")));

    @Override
    public void filterOpenAPI(OpenAPI documento) {
        documento.getComponents().getSchemas().forEach((nome, schema) -> {
            if (schema.getProperties() != null && schema.getRequired() == null) {
                schema.setRequired(sempre(nome, schema));
            }
        });
    }

    private static List<String> sempre(String nome, Schema schema) {
        Set<String> campos = new TreeSet<>(schema.getProperties().keySet());
        campos.removeAll(PODEM_FALTAR.getOrDefault(nome, Set.of()));
        return List.copyOf(campos);
    }
}
