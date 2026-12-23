package logspec.regras;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import logspec.motor.validacao.Problema;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ValidadorSchemaTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final ValidadorSchema VALIDADOR = new ValidadorSchema();

    private ObjectNode exemplo;

    @BeforeEach
    void lerOExemplo() throws IOException {
        exemplo = (ObjectNode) JSON.readTree(Path.of("examples/orangepi.regras.json").toFile());
    }

    @Test
    void oExemploSegueOSchema() {
        assertEquals(List.of(), VALIDADOR.validar(exemplo));
    }

    /** Troca um valor do exemplo e espera um único problema, no caminho e com a mensagem dados. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
        "/versao|\"2.0\"|versao|precisa ser \"1.0\"",
        "/nome|\"\"|nome|ao menos 1",
        "/nome|7|nome|um texto",
        "/regras|{}|regras|uma lista",
        "/regras/0|7|regras[0]|um objeto",
        "/regras/0/id|\"Com Espaço\"|regras[0].id|não segue o formato",
        "/regras/0/severidade|\"GRAVE\"|regras[0].severidade|CRITICO, ERRO, AVISO, INFO, DO_NIVEL",
        "/regras/0/ativa|\"sim\"|regras[0].ativa|true ou false",
        "/regras/0/quando|{}|regras[0].quando|ao menos 1 campo",
        "/regras/0/padrao|[]|regras[0].padrao|ao menos 1 item",
        "/regras/0/relatorio|{\"acao\":\"distribuicao\"}|regras[0].relatorio.campo|obrigatório",
        "/cabecalhosInternos/0/processos|[\"a\",\"a\"]|cabecalhosInternos[0].processos|repetidos",
        "/cabecalhosInternos/0/niveis/WARN|\"DO_NIVEL\"|cabecalhosInternos[0].niveis.WARN|desconhecido",
        "/agrupamentos/0/maxLinhas|1|agrupamentos[0].maxLinhas|mínimo é 2",
        "/agrupamentos/0/maxLinhas|5001|agrupamentos[0].maxLinhas|máximo é 5000",
        "/agrupamentos/0/maxLinhas|2.5|agrupamentos[0].maxLinhas|número inteiro",
        "/heartbeats/0/intervaloSegundos|0|heartbeats[0].intervaloSegundos|maior que 0"
    })
    void apontaOCampoErrado(String ponteiro, String valor, String caminho, String trecho) throws IOException {
        trocar(ponteiro, JSON.readTree(valor));

        umProblema(caminho, trecho);
    }

    /** Um só problema por elemento: os das outras opções do oneOf não aparecem. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
        "{\"tipo\":\"fixo\"}|.texto|obrigatório",
        "{\"tipo\":\"fixo\",\"texto\":\"\"}|.texto|ao menos 1",
        "{\"tipo\":\"fixo\",\"texto\":\"a\",\"nome\":\"b\"}|.nome|não existe",
        "{\"tipo\":\"regex\",\"texto\":\"a\"}|.tipo|fixo, variavel, um_de, espaco, opcional",
        "{\"texto\":\"a\"}|.tipo|obrigatório",
        "{\"tipo\":\"variavel\",\"nome\":\"a\",\"formato\":\"data_hora\"}|.mascara|obrigatório",
        "{\"tipo\":\"variavel\",\"nome\":\"a\",\"formato\":\"data_hora\",\"mascara\":\"\"}|.mascara|ao menos 1",
        "{\"tipo\":\"variavel\",\"nome\":\"a\",\"formato\":\"texto\",\"mascara\":\"HH\"}|``|não é permitido usar: mascara",
        "{\"tipo\":\"opcional\",\"itens\":[{\"tipo\":\"um_de\",\"valores\":[]}]}|.itens[0].valores|ao menos 1"
    })
    void apontaOErroDoTipoEscrito(String elemento, String sufixo, String trecho) throws IOException {
        trocar("/regras/0/padrao/1", JSON.readTree(elemento));

        umProblema("regras[0].padrao[1]" + sufixo, trecho);
    }

    @Test
    void agrupamentoSoAceitaOsCamposDoModo() {
        ObjectNode grupo = (ObjectNode) exemplo.at("/agrupamentos/0");
        grupo.set("fim", grupo.get("continuacao"));

        umProblema("agrupamentos[0]", "não é permitido usar: fim");
    }

    @Test
    void campoNivelENiveisAndamJuntos() {
        ((ObjectNode) exemplo.at("/cabecalhosInternos/0")).remove("niveis");

        umProblema("cabecalhosInternos[0].niveis", "obrigatório");
    }

    @ParameterizedTest
    @ValueSource(strings = {"versao", "nome", "regras"})
    void exigeOsCamposDaRaiz(String campo) {
        exemplo.remove(campo);

        umProblema(campo, "obrigatório");
    }

    @Test
    void devolveTodosOsProblemas() {
        exemplo.remove("nome");
        ((ObjectNode) exemplo.at("/regras/3")).put("prioridade", "urgente");

        assertEquals(List.of("nome", "regras[3].prioridade"),
                VALIDADOR.validar(exemplo).stream().map(Problema::caminho).sorted().toList());
    }

    @Test
    void recusaRaizQueNaoEObjeto() {
        assertFalse(VALIDADOR.validar(JSON.createArrayNode()).isEmpty());
    }

    private void umProblema(String caminho, String trecho) {
        List<Problema> problemas = VALIDADOR.validar(exemplo);

        assertEquals(1, problemas.size(), problemas::toString);
        assertEquals(caminho, problemas.get(0).caminho());
        assertEquals(Problema.Codigo.SCHEMA, problemas.get(0).codigo());
        assertTrue(problemas.get(0).mensagem().contains(trecho), problemas::toString);
    }

    private void trocar(String ponteiro, JsonNode valor) {
        int barra = ponteiro.lastIndexOf('/');
        String campo = ponteiro.substring(barra + 1);
        switch (exemplo.at(ponteiro.substring(0, barra))) {
            case ObjectNode objeto -> objeto.set(campo, valor);
            case ArrayNode lista -> lista.set(Integer.parseInt(campo), valor);
            default -> throw new IllegalArgumentException(ponteiro);
        }
    }
}
