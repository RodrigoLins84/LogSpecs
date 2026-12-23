package logspec.regras;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import logspec.motor.ConjuntoRegrasCompilado;
import logspec.motor.validacao.Problema;
import logspec.motor.validacao.Problema.Codigo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ValidacaoRegrasTest {

    private static final String TEXTO = "{\"tipo\":\"variavel\",\"nome\":\"t\",\"formato\":\"texto\"}";
    private static final String NUMERO = "{\"tipo\":\"variavel\",\"nome\":\"n\",\"formato\":\"inteiro\"}";
    private static final String FIXO = "{\"tipo\":\"fixo\",\"texto\":\"a\"}";

    private final ValidacaoRegras validacao = new ValidacaoRegras();

    @Test
    void oExemploNaoTemErrosNemAvisos() throws IOException {
        ValidacaoRegras.Resultado resultado = validacao.validar(Files.readString(Path.of("examples/orangepi.regras.json")));

        assertEquals(List.of(), resultado.problemas());
        assertTrue(resultado.valido());
        assertEquals(13, resultado.conjunto().regras().size());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{", "{} {}", "{\"nome\":\"a\",\"nome\":\"b\"}"})
    void jsonInvalido(String json) {
        esperar(json, Codigo.JSON_INVALIDO, "");
    }

    /** O JSON pode vir do modelo de linguagem: aninhamento exagerado é erro de validação, e não falha do sistema. */
    @ParameterizedTest
    @ValueSource(ints = {40, 400, 5000})
    void aninhamentoExageradoNaoDerrubaAValidacao(int niveis) {
        String elemento = FIXO;
        for (int i = 0; i < niveis; i++) {
            elemento = opcional(elemento);
        }
        ValidacaoRegras.Resultado resultado = validacao.validar(conjunto("", regra("a", "", elemento)));

        if (niveis == 40) {
            assertEquals(List.of(), resultado.problemas());
            ConjuntoRegrasCompilado.compilar(resultado.conjunto());
        } else {
            assertEquals(List.of(Codigo.JSON_INVALIDO), resultado.problemas().stream().map(Problema::codigo).toList());
        }
    }

    @Test
    void foraDoSchema() {
        esperar(conjunto("", regra("a", "", FIXO).replace("INFO", "GRAVE")), Codigo.SCHEMA, "regras[0].severidade");
    }

    @Test
    void idRepetidoEmCadaLista() {
        esperar(conjunto("", regra("a", "", FIXO), regra("b", "", FIXO), regra("a", "", FIXO)),
                Codigo.ID_REPETIDO, "regras[2].id");
        esperar(conjunto(repetir(cabecalho("c")), regra("a", "", FIXO)), Codigo.ID_REPETIDO, "cabecalhosInternos[1].id");
        esperar(conjunto(repetir(agrupamento("g", trecho("tudo", FIXO))), regra("a", "", FIXO)),
                Codigo.ID_REPETIDO, "agrupamentos[1].id");
        String rajada = "{\"id\":\"x\",\"severidadeMinima\":\"ERRO\",\"janelaSegundos\":5,\"minimo\":3}";
        esperar(conjunto("\"rajadas\":[" + rajada + "," + rajada + "],", regra("a", "", FIXO)),
                Codigo.ID_REPETIDO, "rajadas[1].id");
        String heartbeat = heartbeat("a", "");
        esperar(conjunto("\"heartbeats\":[" + heartbeat + "," + heartbeat + "],", regra("a", "", FIXO)),
                Codigo.ID_REPETIDO, "heartbeats[1].id");
    }

    @Test
    void mesmoIdEmListasDiferentesNaoEProblema() {
        esperarNenhum(conjunto("\"heartbeats\":[" + heartbeat("h", "") + "],", regra("h", "", FIXO)));
    }

    @Test
    void variavelRepetida() {
        esperar(conjunto("", regra("a", "", NUMERO, FIXO, NUMERO)), Codigo.VARIAVEL_REPETIDA, "regras[0].padrao[2].nome");
        esperar(conjunto("", regra("a", "", NUMERO, opcional(FIXO, "{\"tipo\":\"um_de\",\"valores\":[\"x\"],\"nome\":\"n\"}"))),
                Codigo.VARIAVEL_REPETIDA, "regras[0].padrao[1].itens[1].nome");
        esperar(conjunto(agrupamento("g", trecho("tudo", NUMERO), trecho("tudo", NUMERO, FIXO, NUMERO)), regra("a", "", FIXO)),
                Codigo.VARIAVEL_REPETIDA, "agrupamentos[0].continuacao[1].padrao[2].nome");
    }

    @Test
    void referenciaInexistenteEmQuando() {
        esperar(conjunto("", regra("a", "\"quando\":{\"cabecalhoInterno\":\"x\"},", FIXO)),
                Codigo.REFERENCIA_INEXISTENTE, "regras[0].quando.cabecalhoInterno");
        esperar(conjunto("", regra("a", "\"quando\":{\"agrupamento\":\"x\"},", FIXO)),
                Codigo.REFERENCIA_INEXISTENTE, "regras[0].quando.agrupamento");
    }

    @Test
    void referenciaInexistenteEmCampoNivel() {
        esperar(conjunto(cabecalho("c").replace("\"campoNivel\":\"n\"", "\"campoNivel\":\"z\""), regra("a", "", FIXO)),
                Codigo.REFERENCIA_INEXISTENTE, "cabecalhosInternos[0].campoNivel");
    }

    @Test
    void referenciaInexistenteNoRelatorio() {
        esperar(conjunto("", regra("a", "\"relatorio\":{\"acao\":\"distribuicao\",\"campo\":\"z\"},", NUMERO)),
                Codigo.REFERENCIA_INEXISTENTE, "regras[0].relatorio.campo");
        esperar(conjunto("", regra("a", "\"relatorio\":{\"acao\":\"listar\",\"frase\":\"{n} {z} {z}\"},", NUMERO)),
                Codigo.REFERENCIA_INEXISTENTE, "regras[0].relatorio.frase");
    }

    @Test
    void referenciaInexistenteEmHeartbeat() {
        esperar(conjunto("\"heartbeats\":[" + heartbeat("z", "") + "],", regra("a", "", FIXO)),
                Codigo.REFERENCIA_INEXISTENTE, "heartbeats[0].regra");
        esperar(conjunto("\"heartbeats\":[" + heartbeat("a", "\"chave\":[\"n\",\"z\"],") + "],", regra("a", "", NUMERO)),
                Codigo.REFERENCIA_INEXISTENTE, "heartbeats[0].chave[1]");
    }

    @Test
    void variaveisDaContinuacaoContamParaARegraDoAgrupamento() {
        String grupo = agrupamento("g", trecho("tudo", NUMERO));
        String relatorio = "\"relatorio\":{\"acao\":\"listar\",\"frase\":\"{n}\"},";
        String heartbeat = "\"heartbeats\":[" + heartbeat("a", "\"chave\":[\"n\"],") + "],";

        esperarNenhum(conjunto(grupo + heartbeat, regra("a", "\"quando\":{\"agrupamento\":\"g\"}," + relatorio, FIXO)));
        esperar(conjunto(grupo, regra("a", relatorio, FIXO)), Codigo.REFERENCIA_INEXISTENTE, "regras[0].relatorio.frase");
    }

    @Test
    void padraoSemAncora() {
        String contem = "\"casar\":\"contem\",";
        esperar(conjunto("", regra("a", contem, NUMERO)), Codigo.PADRAO_SEM_ANCORA, "regras[0].padrao");
        esperar(conjunto("", regra("a", contem, NUMERO, opcional(FIXO))), Codigo.PADRAO_SEM_ANCORA, "regras[0].padrao");
        esperar(conjunto("", regra("a", contem, NUMERO, FIXO.replace("\"a\"", "\"  \""))),
                Codigo.PADRAO_SEM_ANCORA, "regras[0].padrao");
        esperar(conjunto(agrupamento("g", trecho("contem", NUMERO)), regra("a", "", FIXO)),
                Codigo.PADRAO_SEM_ANCORA, "agrupamentos[0].continuacao[0].padrao");

        esperarNenhum(conjunto("", regra("a", contem, NUMERO, FIXO)));
        esperarNenhum(conjunto("", regra("a", contem, "{\"tipo\":\"um_de\",\"valores\":[\"x\"]}")));
        esperarNenhum(conjunto("", regra("a", "\"casar\":\"inicio\",", NUMERO)));
    }

    @Test
    void heartbeatDeRegraInativa() {
        esperar(conjunto("\"heartbeats\":[" + heartbeat("a", "") + "],", regra("a", "\"ativa\":false,", FIXO)),
                Codigo.HEARTBEAT_REGRA_INATIVA, "heartbeats[0].regra");
    }

    @Test
    void regraEncobertaEAvisoENaoImpedeOUso() {
        ValidacaoRegras.Resultado resultado = validacao.validar(conjunto("", regra("a", "", TEXTO), regra("b", "", FIXO)));

        assertEquals(List.of(Codigo.REGRA_ENCOBERTA), resultado.problemas().stream().map(Problema::codigo).toList());
        assertEquals("regras[1]", resultado.problemas().get(0).caminho());
        assertTrue(resultado.problemas().get(0).aviso());
        assertTrue(resultado.valido());
    }

    @Test
    void regraEncobertaSegueAOrdemDeTeste() {
        String alta = regra("b", "", TEXTO).replace("normal", "alta");

        assertEquals(List.of("regras[0]"), caminhos(conjunto("", regra("a", "", FIXO), alta)));
        assertEquals(List.of(), caminhos(conjunto("", regra("a", "", FIXO), regra("b", "", TEXTO))));
        assertEquals(List.of(), caminhos(conjunto("", regra("a", "\"ativa\":false,", TEXTO), regra("b", "", FIXO))));
    }

    @Test
    void regraEncobertaExigeCondicoesIguaisOuMaisAmplas() {
        String um = "\"quando\":{\"processos\":[\"p\"]},";
        String dois = "\"quando\":{\"processos\":[\"p\",\"q\"]},";
        String comCabecalho = "\"quando\":{\"cabecalhoInterno\":\"c\"},";

        assertEquals(List.of("regras[1]"), caminhos(conjunto("", regra("a", dois, TEXTO), regra("b", um, FIXO))));
        assertEquals(List.of(), caminhos(conjunto("", regra("a", um, TEXTO), regra("b", dois, FIXO))));
        assertEquals(List.of(), caminhos(conjunto("", regra("a", um, TEXTO), regra("b", "", FIXO))));
        assertEquals(List.of("regras[1]"),
                caminhos(conjunto(cabecalho("c"), regra("a", "", TEXTO), regra("b", comCabecalho, FIXO))));
        assertEquals(List.of(), caminhos(conjunto(cabecalho("c"), regra("a", comCabecalho, TEXTO), regra("b", "", FIXO))));
    }

    @Test
    void devolveTodosOsProblemasDaEtapa() {
        assertEquals(List.of("regras[1].id", "regras[0].padrao[1].nome", "regras[1].quando.cabecalhoInterno"),
                caminhos(conjunto("", regra("a", "", NUMERO, NUMERO),
                        regra("a", "\"quando\":{\"cabecalhoInterno\":\"x\"},", FIXO))));
    }

    private void esperar(String json, Codigo codigo, String caminho) {
        ValidacaoRegras.Resultado resultado = validacao.validar(json);

        assertEquals(1, resultado.problemas().size(), resultado.problemas()::toString);
        assertEquals(codigo, resultado.problemas().get(0).codigo(), resultado.problemas()::toString);
        assertEquals(caminho, resultado.problemas().get(0).caminho());
        assertFalse(resultado.problemas().get(0).mensagem().isBlank());
        assertFalse(resultado.valido());
    }

    private void esperarNenhum(String json) {
        assertEquals(List.of(), validacao.validar(json).problemas());
    }

    private List<String> caminhos(String json) {
        return validacao.validar(json).problemas().stream().map(Problema::caminho).toList();
    }

    private static String conjunto(String listas, String... regras) {
        return "{\"versao\":\"1.0\",\"nome\":\"n\"," + listas + "\"regras\":[" + String.join(",", regras) + "]}";
    }

    private static String regra(String id, String extras, String... padrao) {
        return "{\"id\":\"" + id + "\",\"nome\":\"R\",\"categoria\":\"C\",\"severidade\":\"INFO\",\"prioridade\":\"normal\","
                + extras + "\"padrao\":[" + String.join(",", padrao) + "]}";
    }

    /** Repete o único item de {@code "lista":[item],}. */
    private static String repetir(String lista) {
        int inicio = lista.indexOf('[') + 1;
        String item = lista.substring(inicio, lista.length() - 2);
        return lista.substring(0, inicio) + item + "," + item + "],";
    }

    private static String opcional(String... itens) {
        return "{\"tipo\":\"opcional\",\"itens\":[" + String.join(",", itens) + "]}";
    }

    private static String trecho(String casar, String... padrao) {
        return "{\"casar\":\"" + casar + "\",\"padrao\":[" + String.join(",", padrao) + "]}";
    }

    private static String cabecalho(String id) {
        return "\"cabecalhosInternos\":[{\"id\":\"" + id + "\",\"processos\":[\"p\"],\"padrao\":[" + NUMERO
                + "],\"campoNivel\":\"n\",\"niveis\":{\"1\":\"ERRO\"}}],";
    }

    private static String agrupamento(String id, String... continuacao) {
        return "\"agrupamentos\":[{\"id\":\"" + id + "\",\"processos\":[\"p\"],\"modo\":\"continuacao\",\"continuacao\":["
                + String.join(",", continuacao) + "],\"maxLinhas\":10,\"intervaloMaxSegundos\":1}],";
    }

    private static String heartbeat(String regra, String extras) {
        return "{\"id\":\"h\",\"nome\":\"H\",\"regra\":\"" + regra + "\"," + extras
                + "\"intervaloSegundos\":10,\"toleranciaSegundos\":1,\"severidade\":\"ERRO\"}";
    }
}
