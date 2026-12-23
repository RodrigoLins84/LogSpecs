package logspec.motor.cabecalho;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import logspec.motor.leitura.FonteLinhas;
import logspec.motor.leitura.LeitorRegistros;
import logspec.motor.leitura.Registro;
import logspec.motor.modelo.CabecalhoInterno;
import logspec.motor.modelo.Elemento;
import logspec.motor.modelo.Formato;
import logspec.motor.modelo.Severidade;
import logspec.regras.LeitorRegras;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class ReconhecedorCabecalhoTest {

    private static ReconhecedorCabecalho doExemplo;

    @BeforeAll
    static void compilarOExemplo() throws IOException {
        String json = Files.readString(Path.of("examples/orangepi.regras.json"));
        doExemplo = new ReconhecedorCabecalho(new LeitorRegras().ler(json).cabecalhosInternos());
    }

    @Test
    void primeiraLinhaDoExemplo() throws IOException {
        Registro registro = registros("examples/syslog-orangepi.log").get(0);
        CorpoReconhecido corpo = reconhecer(registro);

        assertEquals("standalone.sh", registro.processo());
        assertEquals("2609", registro.pid());
        assertEquals("jboss", corpo.cabecalho());
        assertEquals("INFO", corpo.nivel());
        assertEquals(Severidade.INFO, corpo.severidade());
        assertEquals("lendo 48 para  pino 13", corpo.mensagem());
        assertEquals(Map.of("hora", "21:40:01,101", "nivel", "INFO", "logger", "stdout", "thread", "default task-1"),
                corpo.campos());
    }

    @Test
    void segundaLinhaDoFormatoIsoTemCabecalhoJboss() throws IOException {
        List<Registro> registros = registros("examples/syslog-formato-iso.log");

        assertNull(reconhecer(registros.get(0)).cabecalho());
        CorpoReconhecido segunda = reconhecer(registros.get(1));
        assertEquals("jboss", segunda.cabecalho());
        assertEquals("AppDemo Thread Pool 1 !", segunda.campos().get("thread"));
        assertEquals("achou iface tun0", segunda.mensagem());
    }

    @Test
    void contaOsCabecalhosDoExemploInteiro() throws IOException {
        Map<String, Integer> contagem = new TreeMap<>();
        for (Registro registro : registros("examples/syslog-orangepi.log")) {
            contagem.merge(registro.processo() + "/" + reconhecer(registro).cabecalho(), 1, Integer::sum);
        }

        assertEquals(Map.of(
                "CRON/null", 13,
                "NetworkManager/networkmanager", 2,
                "kernel/kernel", 11,
                "sshd/null", 1,
                "standalone.sh/jboss", 238,
                "standalone.sh/null", 6,
                "systemd-resolved/null", 1,
                "systemd/null", 3), contagem);
    }

    @Test
    void cabecalhoSemNivelNaoDefineSeveridade() {
        CorpoReconhecido corpo = doExemplo.reconhecer("kernel", "[   12.5] eth0: up");

        assertEquals("kernel", corpo.cabecalho());
        assertNull(corpo.nivel());
        assertNull(corpo.severidade());
        assertEquals("eth0: up", corpo.mensagem());
    }

    @Test
    void nivelForaDaTabelaNaoDefineSeveridade() {
        CorpoReconhecido corpo = doExemplo.reconhecer("NetworkManager", "<debug> [1.5] x");

        assertEquals("debug", corpo.nivel());
        assertNull(corpo.severidade());
        assertEquals("x", corpo.mensagem());
    }

    @Test
    void soTestaOsProcessosListados() {
        CorpoReconhecido corpo = doExemplo.reconhecer("CRON", "[1.5] x");

        assertEquals(new CorpoReconhecido(null, Map.of(), null, null, "[1.5] x"), corpo);
    }

    @Test
    void oPrimeiroQueCasarVence() {
        ReconhecedorCabecalho reconhecedor = new ReconhecedorCabecalho(List.of(
                cabecalho("numero", new Elemento.Variavel("n", Formato.INTEIRO, null)),
                cabecalho("palavra", new Elemento.Variavel("p", Formato.PALAVRA, null)),
                cabecalho("outra", new Elemento.Variavel("o", Formato.PALAVRA, null))));

        assertEquals("numero", reconhecedor.reconhecer("p", "1 a").cabecalho());
        assertEquals("palavra", reconhecedor.reconhecer("p", "a 1").cabecalho());
    }

    private static CabecalhoInterno cabecalho(String id, Elemento elemento) {
        return new CabecalhoInterno(id, List.of("p"), List.of(elemento), null, null);
    }

    private static CorpoReconhecido reconhecer(Registro registro) {
        return doExemplo.reconhecer(registro.processo(), registro.corpo());
    }

    private static List<Registro> registros(String arquivo) throws IOException {
        List<Registro> registros = new ArrayList<>();
        LeitorRegistros.ler(List.of(FonteLinhas.deArquivo(Path.of(arquivo))), LocalDate.of(2026, 9, 8), registros::add);
        return registros;
    }
}
