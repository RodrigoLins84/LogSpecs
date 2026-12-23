package logspec.motor.padrao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import logspec.motor.modelo.Casar;
import logspec.motor.modelo.Elemento;
import logspec.motor.modelo.Formato;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class CompiladorPadraoTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '"', value = {
        "INTEIRO|48", "INTEIRO|-7",
        "DECIMAL|12345.678", "DECIMAL|-3", "DECIMAL|0.5",
        "PALAVRA|tun0", "PALAVRA|br.appdemo.Coletor", "PALAVRA|ação",
        "TEXTO|qualquer coisa [com] (tudo)", "TEXTO|\"\"",
        "IP|10.0.0.9", "IP|fe80::1", "IP|::1",
        "CAMINHO|/var/log/syslog", "CAMINHO|C:\\temp[1]",
        "DURACAO|15ms", "DURACAO|1.5 s", "DURACAO|3min", "DURACAO|2h", "DURACAO|7us", "DURACAO|4m",
        "HEXADECIMAL|0x1F", "HEXADECIMAL|3f1c0b7a9d2e4c10",
        "CLASSE_JAVA|java.lang.IllegalStateException", "CLASSE_JAVA|br.appdemo.Coletor$Interno"
    })
    void formatoCasa(Formato formato, String valor) {
        PadraoCompilado padrao = compilar(Casar.TUDO, variavel("v", formato));

        assertEquals(Map.of("v", valor), padrao.casar(valor).orElseThrow().campos());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '"', value = {
        "INTEIRO|4.8", "INTEIRO|abc", "INTEIRO|--7", "INTEIRO|\"\"",
        "DECIMAL|1.", "DECIMAL|.5", "DECIMAL|1,5",
        "PALAVRA|duas palavras", "PALAVRA|a[1]", "PALAVRA|\"\"",
        "IP|10.0.0", "IP|1234.0.0.1", "IP|servidor",
        "CAMINHO|/var/meu log", "CAMINHO|\"\"",
        "DURACAO|15", "DURACAO|ms", "DURACAO|15 dias",
        "HEXADECIMAL|0xZZ", "HEXADECIMAL|xyz",
        "CLASSE_JAVA|Exception", "CLASSE_JAVA|java.lang.thread", "CLASSE_JAVA|java..Lang"
    })
    void formatoNaoCasa(Formato formato, String valor) {
        assertTrue(compilar(Casar.TUDO, variavel("v", formato)).casar(valor).isEmpty());
    }

    @Test
    void textoPegaOMenorTrechoEPrecisaDoQueVemDepois() {
        PadraoCompilado padrao = compilar(Casar.TUDO, variavel("a", Formato.TEXTO), fixo(": "), variavel("b", Formato.TEXTO));

        assertEquals(Map.of("a", "x", "b", "y: z"), padrao.casar("x: y: z").orElseThrow().campos());
        assertTrue(padrao.casar("sem separador").isEmpty());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '"', value = {
        "HH:mm:ss,SSS|21:40:01,101|true",
        "HH:mm:ss,SSS|21:40:01.101|false",
        "HH:mm:ss,SSS|21:40:01,10|false",
        "yyyy-MM-ddTHH:mm:ss.SSSSSS|2026-09-07T21:40:01.101532|true",
        "yyyy-MM-ddTHH:mm:ss.SSSSSS|2026-09-07T21:40:01.101|false",
        "MMM dd HH:mm|Sep  7 21:40|true",
        "MMM dd HH:mm|Sep 07 21:40|true",
        "MMM dd HH:mm|Sep 7 21:40|false",
        "MMM dd HH:mm|09 07 21:40|false",
        "[dd.MM.yyyy]|[07.09.2026]|true",
        "[dd.MM.yyyy]|[07x09x2026]|false"
    })
    void dataHoraSegueAMascara(String mascara, String valor, boolean casa) {
        PadraoCompilado padrao = compilar(Casar.TUDO, new Elemento.Variavel("v", Formato.DATA_HORA, mascara));

        assertEquals(casa, padrao.casar(valor).isPresent());
    }

    @Test
    void fixoELiteralComEspacosElasticos() {
        PadraoCompilado padrao = compilar(Casar.TUDO, fixo("a.b  (c)* $1 "), fixo("\\E"));

        assertTrue(padrao.casar("a.b (c)*\t  $1   \\E").isPresent());
        assertFalse(padrao.casar("aXb (c)* $1 \\E").isPresent());
        assertFalse(padrao.casar("a.b(c)* $1 \\E").isPresent());
    }

    @Test
    void umDeTestaAOpcaoMaisLongaPrimeiro() {
        PadraoCompilado comNome = compilar(Casar.INICIO, new Elemento.UmDe(List.of("WARN", "WARNING", "a.c"), "nivel"));
        PadraoCompilado semNome = compilar(Casar.INICIO, new Elemento.UmDe(List.of("WARN", "WARNING"), null));

        assertEquals(new Casamento(Map.of("nivel", "WARNING"), 7), comNome.casar("WARNING: x").orElseThrow());
        assertEquals(new Casamento(Map.of(), 7), semNome.casar("WARNING: x").orElseThrow());
        assertTrue(comNome.casar("abc").isEmpty());
    }

    @Test
    void espacoExigeAoMenosUm() {
        PadraoCompilado padrao = compilar(Casar.TUDO, fixo("a"), new Elemento.Espaco(), fixo("b"));

        assertTrue(padrao.casar("a \t b").isPresent());
        assertTrue(padrao.casar("ab").isEmpty());
    }

    @Test
    void opcionalAusenteNaoViraCampo() {
        PadraoCompilado padrao = compilar(Casar.TUDO, fixo("a"),
                new Elemento.Opcional(List.of(fixo(": "), variavel("detalhe", Formato.TEXTO))));

        assertEquals(Map.of("detalhe", "x"), padrao.casar("a: x").orElseThrow().campos());
        assertEquals(Map.of(), padrao.casar("a").orElseThrow().campos());
        assertEquals(List.of("detalhe"), padrao.variaveis());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '"', value = {
        "TUDO|erro 5|true", "TUDO|\"  erro 5 \"|true", "TUDO|erro 5 x|false", "TUDO|x erro 5|false",
        "INICIO|erro 5 x|true", "INICIO|\" erro 5\"|false", "INICIO|x erro 5|false",
        "CONTEM|x erro 5 x|true", "CONTEM|x erro|false"
    })
    void modosDeCasar(Casar casar, String texto, boolean casa) {
        PadraoCompilado padrao = compilar(casar, fixo("erro "), variavel("n", Formato.INTEIRO));

        assertEquals(casa, padrao.casar(texto).isPresent());
    }

    @Test
    void recusaPadraoInvalido() {
        assertThrows(PadraoInvalidoException.class, () -> compilar(Casar.TUDO));
        assertThrows(PadraoInvalidoException.class, () -> compilar(Casar.TUDO, variavel("d", Formato.DATA_HORA)));
        assertThrows(PadraoInvalidoException.class, () -> compilar(Casar.TUDO,
                variavel("a", Formato.TEXTO), new Elemento.Opcional(List.of(variavel("a", Formato.TEXTO)))));
    }

    @ParameterizedTest
    @EnumSource(Casar.class)
    void muitosTextosContraLinhaEnormeTerminamRapido(Casar casar) {
        List<Elemento> elementos = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            elementos.add(variavel("v" + i, Formato.TEXTO));
            elementos.add(fixo("a"));
        }
        PadraoCompilado casa = CompiladorPadrao.compilar(elementos, casar);
        elementos.set(59, fixo("Z"));
        PadraoCompilado naoCasa = CompiladorPadrao.compilar(elementos, casar);
        String linha = "a".repeat(100_000);

        assertTimeout(Duration.ofSeconds(1), () -> assertTrue(casa.casar(linha).isPresent()));
        assertTimeout(Duration.ofSeconds(1), () -> assertTrue(naoCasa.casar(linha).isEmpty()));
    }

    private static PadraoCompilado compilar(Casar casar, Elemento... elementos) {
        return CompiladorPadrao.compilar(List.of(elementos), casar);
    }

    private static Elemento fixo(String texto) {
        return new Elemento.Fixo(texto);
    }

    private static Elemento variavel(String nome, Formato formato) {
        return new Elemento.Variavel(nome, formato, null);
    }
}
