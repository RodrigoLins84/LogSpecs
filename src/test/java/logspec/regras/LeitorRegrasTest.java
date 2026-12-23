package logspec.regras;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import logspec.motor.modelo.Agrupamento;
import logspec.motor.modelo.CabecalhoInterno;
import logspec.motor.modelo.Casar;
import logspec.motor.modelo.ConjuntoRegras;
import logspec.motor.modelo.Elemento;
import logspec.motor.modelo.Formato;
import logspec.motor.modelo.Heartbeat;
import logspec.motor.modelo.Rajada;
import logspec.motor.modelo.Regra;
import logspec.motor.modelo.Severidade;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class LeitorRegrasTest {

    private final LeitorRegras leitor = new LeitorRegras();

    @Test
    void leOExemploCompleto() throws IOException {
        ConjuntoRegras conjunto = leitor.ler(Files.readString(Path.of("examples/orangepi.regras.json")));

        assertEquals("1.0", conjunto.versao());
        assertEquals("orangepipcplus", conjunto.nome());
        assertEquals(List.of("jboss", "networkmanager", "kernel"),
                conjunto.cabecalhosInternos().stream().map(CabecalhoInterno::id).toList());
        assertEquals(13, conjunto.regras().size());

        CabecalhoInterno jboss = conjunto.cabecalhosInternos().get(0);
        assertEquals(new Elemento.Variavel("hora", Formato.DATA_HORA, "HH:mm:ss,SSS"), jboss.padrao().get(0));
        assertEquals(new Elemento.Espaco(), jboss.padrao().get(1));
        assertEquals("nivel", jboss.campoNivel());
        assertEquals(Severidade.AVISO, jboss.niveis().get("WARN"));

        Agrupamento java = conjunto.agrupamentos().get(0);
        assertEquals(Agrupamento.Modo.CONTINUACAO, java.modo());
        assertEquals(Casar.INICIO, java.continuacao().get(0).casar());
        assertEquals(List.of(), java.inicio());
        assertEquals(500, java.maxLinhas());

        Regra gpio = conjunto.regras().get(0);
        assertTrue(gpio.ativa());
        assertEquals(Casar.TUDO, gpio.casar());
        assertEquals(Regra.SeveridadeRegra.DO_NIVEL, gpio.severidade());
        assertEquals(Regra.Prioridade.ALTA, gpio.prioridade());
        assertEquals("jboss", gpio.quando().cabecalhoInterno());
        assertEquals(new Regra.Relatorio(Regra.Relatorio.Acao.DISTRIBUICAO, "valor", null), gpio.relatorio());

        assertEquals(new Heartbeat("hb_gpio", "Leitura do GPIO", "gpio_leitura", List.of("pino"), 11, 5, Severidade.ERRO),
                conjunto.heartbeats().get(0));
        assertEquals(List.of(new Rajada("erros_repetidos", Severidade.ERRO, 5, 3)), conjunto.rajadas());
    }

    @Test
    void preencheOsValoresPadrao() {
        ConjuntoRegras conjunto = leitor.ler(comPadrao("{\"tipo\":\"fixo\",\"texto\":\"a\"}"));

        Regra regra = conjunto.regras().get(0);
        assertTrue(regra.ativa());
        assertEquals(Casar.TUDO, regra.casar());
        assertEquals(List.of(), regra.quando().processos());
        assertEquals(Regra.Relatorio.Acao.CONTAR, regra.relatorio().acao());
        assertEquals(List.of(), conjunto.heartbeats());
    }

    @Test
    void leRegraInativaEElementosAninhados() {
        String json = comPadrao("{\"tipo\":\"opcional\",\"itens\":[{\"tipo\":\"um_de\",\"valores\":[\"a\",\"b\"]}]}")
                .replace("\"id\":\"r\"", "\"id\":\"r\",\"ativa\":false");

        Regra regra = leitor.ler(json).regras().get(0);

        assertFalse(regra.ativa());
        assertEquals(List.of(new Elemento.Opcional(List.of(new Elemento.UmDe(List.of("a", "b"), null)))), regra.padrao());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{\"tipo\":\"regex\",\"texto\":\"a\"}",
        "{\"texto\":\"a\"}",
        "{\"tipo\":\"fixo\",\"texto\":\"a\",\"sobra\":1}",
        "{\"tipo\":\"variavel\",\"nome\":\"a\",\"formato\":\"numero\"}",
        "{\"tipo\":\"variavel\",\"nome\":\"a\",\"formato\":\"INTEIRO\"}",
        "{\"tipo\":\"variavel\",\"nome\":\"a\",\"formato\":0}",
        "{\"tipo\":\"fixo\",\"texto\":\"a\",\"texto\":\"b\"}"
    })
    void recusaElementoInvalidoComOCaminho(String elemento) {
        RegrasIlegiveisException erro = assertThrows(RegrasIlegiveisException.class,
                () -> leitor.ler(comPadrao("{\"tipo\":\"espaco\"}," + elemento)));

        assertTrue(erro.caminho().startsWith("regras[0].padrao[1]"), erro::caminho);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "null", "{", "[]", "{} {}"})
    void recusaDocumentoInvalido(String json) {
        assertThrows(RegrasIlegiveisException.class, () -> leitor.ler(json));
    }

    private static String comPadrao(String elementos) {
        return """
                {"versao":"1.0","nome":"n","regras":[{"id":"r","nome":"R","categoria":"C",
                "severidade":"INFO","prioridade":"normal","padrao":[%s]}]}""".formatted(elementos);
    }
}
