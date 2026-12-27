package logspec.assistente;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.util.Arrays;
import java.util.List;
import logspec.Api;
import logspec.analise.ConsultaEventos.EventoParaRegra;
import logspec.assistente.AvaliadorDeSugestao.Avaliacao;
import org.junit.jupiter.api.Test;

class AvaliadorDeSugestaoTest {

    private static final String PORTA = "{\"tipo\": \"variavel\", \"nome\": \"porta\", \"formato\": \"inteiro\"}";

    @Test
    void osExemplosDoPedidoPassamPelaPropriaAvaliacao() {
        for (ConversaDeSugestao.Exemplo exemplo : ConversaDeSugestao.EXEMPLOS) {
            Avaliacao avaliacao = avaliar(exemplo.resposta(), exemplo.mensagens().toArray(String[]::new));
            assertEquals(List.of(), avaliacao.erros(), exemplo.resposta());
            assertEquals(List.of(), avaliacao.avisos());
        }
    }

    @Test
    void precisaCasarComTodasEDizOndeFalha() {
        String partes = "{\"tipo\": \"fixo\", \"texto\": \"porta \"}, " + PORTA
                + ", {\"tipo\": \"fixo\", \"texto\": \" ok\"}";

        assertTrue(avaliar(sugestao(partes), "porta 1 ok", "porta  2 ok").serve());

        Avaliacao falhou = avaliar(sugestao(partes), "porta 1 ok", "porta 2 ruim", "porta x");
        assertFalse(falhou.serve());
        assertEquals(List.of("porta 2 ruim", "porta x"), falhou.naoCasaram());
        assertEquals(List.of("A regra não casa com 2 de 3 mensagens. Na primeira delas, a falha começa na parte 3,"
                + " um texto fixo"), falhou.erros());

        assertTrue(avaliar(sugestao(partes), "porta 1 ok demais").erros().getFirst().contains("sobra texto no fim"));
    }

    @Test
    void variavelRepetidaVoltaComOCaminho() {
        Avaliacao avaliacao = avaliar(
                sugestao(PORTA + ", {\"tipo\": \"fixo\", \"texto\": \":\"}, " + PORTA), "1:2");
        assertNull(avaliacao.regra());
        assertEquals(List.of("padrao[2].nome: A variável \"porta\" já foi usada neste padrão"), avaliacao.erros());
    }

    @Test
    void recusaPadraoVazioOuSemTextoFixo() {
        assertFalse(avaliar(sugestao(""), "a").serve());

        Avaliacao ampla = avaliar(
                sugestao("{\"tipo\": \"variavel\", \"nome\": \"tudo\", \"formato\": \"texto\"}"), "qualquer coisa");
        assertTrue(ampla.erros().getFirst().contains("nenhum texto fixo"));
    }

    @Test
    void avisaQuandoOutraRegraJaReconhece() {
        Avaliacao avaliacao = avaliar(sugestao("{\"tipo\": \"fixo\", \"texto\": \"Clock change detected\"}"),
                "Clock change detected");
        assertEquals(List.of(), avaliacao.erros());
        assertEquals(1, avaliacao.avisos().size());
        assertTrue(avaliacao.avisos().getFirst().contains("relogio_ajustado"));
    }

    private static String sugestao(String partes) {
        return "{\"id\": \"x\", \"nome\": \"X\", \"categoria\": \"X\", \"severidade\": \"INFO\", \"partes\": ["
                + partes + "]}";
    }

    private static Avaliacao avaliar(String resposta, String... mensagens) {
        List<EventoParaRegra> eventos = Arrays.stream(mensagens)
                .map(m -> new EventoParaRegra(1, "p", null, null, null, m)).toList();
        return new AvaliadorDeSugestao(Api.regras(), eventos).avaliar(ConversorDeSugestao.converter(
                resposta, JsonNodeFactory.instance.objectNode(), id -> false).orElseThrow());
    }
}
