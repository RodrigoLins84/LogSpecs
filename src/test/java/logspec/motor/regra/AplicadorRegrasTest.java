package logspec.motor.regra;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import logspec.motor.cabecalho.CorpoReconhecido;
import logspec.motor.modelo.Casar;
import logspec.motor.modelo.Elemento;
import logspec.motor.modelo.Formato;
import logspec.motor.modelo.Regra;
import logspec.motor.modelo.Regra.Condicoes;
import logspec.motor.modelo.Regra.Prioridade;
import org.junit.jupiter.api.Test;

class AplicadorRegrasTest {

    private static final Elemento TEXTO = new Elemento.Variavel("t", Formato.TEXTO, null);

    @Test
    void aPrioridadeVemAntesDaOrdemDaLista() {
        assertEquals("c", aplicada("p", null, null,
                regra("a", Prioridade.BAIXA, null), regra("b", Prioridade.NORMAL, null),
                regra("c", Prioridade.ALTA, null), regra("d", Prioridade.ALTA, null)));
        assertEquals("b", aplicada("p", null, null,
                regra("a", Prioridade.BAIXA, null), regra("b", Prioridade.NORMAL, null)));
    }

    @Test
    void pulaRegraInativaEPadraoQueNaoCasa() {
        Regra inativa = new Regra("a", "R", false, "C", Regra.SeveridadeRegra.INFO, Prioridade.ALTA, null, null,
                List.of(TEXTO), null);
        Regra outra = new Regra("b", "R", null, "C", Regra.SeveridadeRegra.INFO, Prioridade.ALTA, null, null,
                List.of(new Elemento.Fixo("outra coisa")), null);

        assertEquals("c", aplicada("p", null, null, inativa, outra, regra("c", Prioridade.BAIXA, null)));
        assertEquals("nenhuma", aplicada("p", null, null, inativa, outra));
    }

    @Test
    void todasAsCondicoesPrecisamValer() {
        Regra regra = regra("a", Prioridade.ALTA, new Condicoes(List.of("p", "q"), "cab", "grupo"));

        assertEquals("a", aplicada("p", "cab", "grupo", regra));
        assertEquals("a", aplicada("q", "cab", "grupo", regra));
        assertEquals("nenhuma", aplicada("r", "cab", "grupo", regra));
        assertEquals("nenhuma", aplicada("p", "outro", "grupo", regra));
        assertEquals("nenhuma", aplicada("p", null, "grupo", regra));
        assertEquals("nenhuma", aplicada("p", "cab", "outro", regra));
        assertEquals("nenhuma", aplicada("p", "cab", null, regra));
    }

    @Test
    void regraSemCondicaoDeAgrupamentoTambemValeParaGrupos() {
        assertEquals("a", aplicada("p", null, "grupo", regra("a", Prioridade.ALTA, null)));
    }

    @Test
    void testaSoAMensagemEDevolveSoOsCamposDaRegra() {
        Regra regra = new Regra("a", "R", null, "C", Regra.SeveridadeRegra.INFO, Prioridade.ALTA, null, Casar.TUDO,
                List.of(new Elemento.Fixo("lendo "), new Elemento.Variavel("valor", Formato.INTEIRO, null)), null);
        CorpoReconhecido corpo = new CorpoReconhecido("cab", Map.of("nivel", "INFO"), "INFO", null, " lendo  48 ");

        assertEquals(Map.of("valor", "48"),
                new AplicadorRegras(List.of(regra)).aplicar("p", corpo, null).orElseThrow().campos());
    }

    private static String aplicada(String processo, String cabecalho, String agrupamento, Regra... regras) {
        CorpoReconhecido corpo = new CorpoReconhecido(cabecalho, Map.of(), null, null, "mensagem");
        return new AplicadorRegras(List.of(regras)).aplicar(processo, corpo, agrupamento)
                .map(a -> a.regra().id()).orElse("nenhuma");
    }

    private static Regra regra(String id, Prioridade prioridade, Condicoes quando) {
        return new Regra(id, "R", null, "C", Regra.SeveridadeRegra.INFO, prioridade, quando, null, List.of(TEXTO), null);
    }
}
