package logspec.enviador;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class EnvioIT {

    @TempDir
    Path pasta;

    /** Vinte por segundo: só a data não bastaria para recomeçar. */
    static List<String> linhas(int de, int ate) {
        return IntStream.range(de, ate).mapToObj(i -> String.format("Sep  7 %02d:%02d:%02d orangepi app[%d]: ação %s",
                i / 72_000, i / 1200 % 60, i / 20 % 60, i, i % 3 == 0 ? "\"igual\"" : "nº " + i)).toList();
    }

    @SafeVarargs
    static List<String> juntas(List<String>... partes) {
        return Stream.of(partes).flatMap(List::stream).toList();
    }

    @ParameterizedTest
    @CsvSource({"false,false", "true,false", "false,true", "true,true"})
    void interrompidoEmQualquerPagina(boolean gravada, boolean semEstado) throws Exception {
        List<String> linhas = linhas(0, 4500);
        for (int pagina = 1; pagina <= 5; pagina++) {
            Maquina maquina = new Maquina(pasta);
            maquina.acrescentar(linhas);
            assertTrue(maquina.enviarEMatar(pagina, gravada));
            assertEquals(Math.min(4500, (gravada ? pagina : pagina - 1) * 1000), maquina.servidor.quantas(maquina.log));
            if (semEstado) {
                Files.deleteIfExists(maquina.estado);
            }
            maquina.enviar();
            maquina.conferir(linhas);
        }
    }

    @Test
    void respostaPerdida() throws Exception {
        List<String> linhas = linhas(0, 3500);
        Maquina maquina = new Maquina(pasta);
        maquina.acrescentar(linhas);
        try (Intermediario meio = new Intermediario(maquina.servidor.endereco())) {
            // A repetição de cada página é a chamada par: o servidor responde 409.
            meio.depois = pagina -> pagina % 2 == 0;
            Enviador.Saida saida = Enviador.esperar(maquina.iniciar(meio.endereco()));
            assertEquals(0, saida.codigo(), saida.texto());
        }
        maquina.conferir(linhas);
    }

    @Test
    void estadoVelhoOuDeOutroLogEhCorrigidoPeloServidor() throws Exception {
        Maquina maquina = new Maquina(pasta);
        maquina.acrescentar(linhas(0, 1500));
        maquina.enviar();
        byte[] velho = Files.readAllBytes(maquina.estado);
        maquina.acrescentar(linhas(1500, 1600));
        maquina.enviar();
        Files.write(maquina.estado, velho);
        maquina.acrescentar(linhas(1600, 1700));
        maquina.enviar();
        maquina.conferir(linhas(0, 1700));

        // O servidor deste não tem nada.
        Maquina outra = new Maquina(pasta);
        Files.write(outra.estado, velho);
        outra.acrescentar(linhas(0, 1700));
        outra.enviar();
        outra.conferir(linhas(0, 1700));
    }

    @Test
    void linhaPelaMetadeEspera() throws Exception {
        Maquina maquina = new Maquina(pasta);
        maquina.acrescentar("Sep  7 21:40:01 orangepi app: a\nSep  7 21:40:02 oran");
        maquina.enviar();
        maquina.conferir(List.of("Sep  7 21:40:01 orangepi app: a"));
        assertTrue(maquina.enviar().contains("Nada novo"));
        maquina.acrescentar("gepi app: b\n");
        maquina.enviar();
        maquina.conferir(List.of("Sep  7 21:40:01 orangepi app: a", "Sep  7 21:40:02 orangepi app: b"));
    }

    @Test
    void duasAoMesmoTempo() throws Exception {
        List<String> linhas = linhas(0, 2500);
        Maquina maquina = new Maquina(pasta);
        maquina.acrescentar(linhas);
        try (Intermediario meio = new Intermediario(maquina.servidor.endereco())) {
            var chegou = new CountDownLatch(1);
            var liberar = new CountDownLatch(1);
            meio.antes = pagina -> {
                chegou.countDown();
                try {
                    liberar.await();
                } catch (InterruptedException e) {
                    return false;
                }
                return true;
            };
            Process primeira = maquina.iniciar(meio.endereco());
            chegou.await();
            Enviador.Saida segunda = Enviador.esperar(maquina.iniciar(meio.endereco()));
            assertEquals(0, segunda.codigo());
            assertTrue(segunda.texto().contains("Outra execução"), segunda.texto());
            assertEquals(1, meio.paginas());
            liberar.countDown();
            assertEquals(0, Enviador.esperar(primeira).codigo());
        }
        maquina.conferir(linhas);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void rotacaoEntreDuasExecucoes(boolean compactado) throws Exception {
        Maquina maquina = new Maquina(pasta);
        maquina.acrescentar(linhas(0, 1500));
        maquina.enviar();
        // O que chegou depois do último envio ficou no arquivo antigo, sem a quebra da última linha.
        maquina.acrescentar(String.join("\n", linhas(1500, 3200)));
        maquina.renomear(maquina.syslog, maquina.rotacionado(".1"));
        if (compactado) {
            maquina.compactar(maquina.rotacionado(".1"));
        }
        maquina.acrescentar(linhas(3200, 3300));
        String saida = maquina.enviar();
        assertFalse(saida.contains("Aviso"), saida);
        maquina.conferir(linhas(0, 3300));
        assertTrue(maquina.enviar().contains("Nada novo"));
    }

    @Test
    void variasRotacoesEntreDuasExecucoes() throws Exception {
        Maquina maquina = new Maquina(pasta);
        maquina.acrescentar(linhas(0, 10));
        maquina.enviar();
        maquina.acrescentar(linhas(10, 20));
        maquina.renomear(maquina.syslog, maquina.rotacionado(".3"));
        maquina.compactar(maquina.rotacionado(".3"));
        Arquivos.gravar(maquina.rotacionado(".2.gz"), String.join("\n", linhas(20, 1500)) + "\n");
        Arquivos.gravar(maquina.rotacionado(".1"), String.join("\n", linhas(1500, 1510)) + "\n");
        maquina.acrescentar(linhas(1510, 1520));
        maquina.enviar();
        maquina.conferir(linhas(0, 1520));
    }

    @Test
    void logoDepoisDaRotacaoOProgramaAindaEscreveNoArquivoAntigo() throws Exception {
        Maquina maquina = new Maquina(pasta);
        maquina.acrescentar(linhas(0, 10));
        maquina.renomear(maquina.syslog, maquina.rotacionado(".1"));
        Files.createFile(maquina.syslog);
        // O arquivo novo ainda está vazio: a linha pela metade no antigo pode continuar.
        Files.writeString(maquina.rotacionado(".1"), "Sep  7 23:", StandardOpenOption.APPEND);
        maquina.enviar();
        maquina.conferir(linhas(0, 10));
        Files.writeString(maquina.rotacionado(".1"), "00:00 orangepi app: fim\n", StandardOpenOption.APPEND);
        maquina.acrescentar("Sep  7 23:00:01 orangepi app: novo\n");
        maquina.enviar();
        maquina.conferir(juntas(linhas(0, 10),
                List.of("Sep  7 23:00:00 orangepi app: fim", "Sep  7 23:00:01 orangepi app: novo")));
    }

    @Test
    void arquivoDoMarcadorSumiu() throws Exception {
        Maquina maquina = new Maquina(pasta);
        // O .2.gz já tinha sido enviado; o .1, em que o envio parou, foi apagado.
        Arquivos.gravar(maquina.rotacionado(".2.gz"), String.join("\n", linhas(0, 100)) + "\n");
        maquina.acrescentar(linhas(100, 200));
        maquina.enviar();
        Files.delete(maquina.syslog);
        maquina.acrescentar(linhas(400, 500));
        String saida = maquina.enviar();
        assertTrue(saida.contains("Pode haver um buraco"), saida);
        assertTrue(saida.contains("puladas: 100"), saida);
        maquina.conferir(juntas(linhas(0, 200), linhas(400, 500)));
        assertFalse(maquina.enviar().contains("Aviso"));
    }

    /** Copia o log para o disco, faz a rotação lá e esvazia o da memória, como o armbian-ramlog. */
    @Test
    void rotacaoDoArmbianEmOutraPasta() throws Exception {
        Maquina maquina = new Maquina(pasta);
        Path disco = Files.createDirectory(maquina.syslog.getParent().resolveSibling("log.hdd"));
        Arquivos.gravar(disco.resolve("syslog.1"), String.join("\n", linhas(0, 1100)) + "\n");
        maquina.acrescentar(linhas(1100, 1200));
        maquina.rotacionados = disco;
        maquina.enviar();
        maquina.conferir(linhas(0, 1200));

        maquina.acrescentar(linhas(1200, 1300));
        maquina.renomear(disco.resolve("syslog.1"), disco.resolve("syslog.2"));
        maquina.compactar(disco.resolve("syslog.2"));
        Files.copy(maquina.syslog, disco.resolve("syslog.1"));
        // Uma execução entre a cópia e o esvaziamento vê o mesmo log nos dois lugares.
        String saida = maquina.enviar();
        assertFalse(saida.contains("Aviso"), saida);
        maquina.conferir(linhas(0, 1300));
        maquina.acrescentar(linhas(1300, 1310));
        Files.copy(maquina.syslog, disco.resolve("syslog.1"), StandardCopyOption.REPLACE_EXISTING);
        Files.write(maquina.syslog, new byte[0]);
        maquina.acrescentar(linhas(1310, 1400));
        saida = maquina.enviar();
        assertFalse(saida.contains("Aviso"), saida);
        maquina.conferir(linhas(0, 1400));
    }

    @Test
    void semOCampoAvisaDosRotacionadosDoArmbian() throws Exception {
        Maquina maquina = new Maquina(pasta);
        Path disco = Files.createDirectory(maquina.syslog.getParent().resolveSibling("log.hdd"));
        Arquivos.gravar(disco.resolve("syslog.1"), "antiga\n");
        maquina.acrescentar(linhas(0, 1));
        String saida = maquina.enviar();
        assertTrue(saida.contains("rotacionados=" + disco), saida);
        maquina.rotacionados = disco.resolve("nao-existe");
        Files.delete(maquina.estado);
        maquina.acrescentar(linhas(1, 2));
        maquina.enviar();
        Files.write(maquina.syslog, new byte[0]);
        assertEquals(1, Enviador.esperar(maquina.iniciar(maquina.servidor.endereco())).codigo());
    }

    @Test
    void linhaGiganteEhDivididaSemPerda() throws Exception {
        Maquina maquina = new Maquina(pasta);
        String gigante = "\0".repeat(2 * 1024 * 1024 + 5) + "Sep  7 21:40:01 orangepi app: depois da queda";
        maquina.acrescentar(List.of("Sep  7 21:40:00 orangepi app: a", gigante, "Sep  7 21:40:02 orangepi app: b"));
        String saida = maquina.enviar();
        assertTrue(saida.contains("mais de 1 MB"), saida);
        List<String> gravadas = maquina.servidor.linhas(maquina.log);
        assertEquals(5, gravadas.size());
        assertEquals(gigante.replace('\0', '\uFFFD'), String.join("", gravadas.subList(1, 4)));
    }

    @Test
    void errosSaemComCodigoUm() throws Exception {
        Maquina semArquivo = new Maquina(pasta);
        Enviador.Saida saida = Enviador.esperar(semArquivo.iniciar(semArquivo.servidor.endereco()));
        assertEquals(1, saida.codigo());
        assertTrue(saida.texto().contains("Não achei o arquivo " + semArquivo.syslog), saida.texto());

        Maquina semServidor = new Maquina(pasta);
        semServidor.acrescentar(linhas(0, 1));
        saida = Enviador.esperar(semServidor.iniciar(java.net.URI.create("http://127.0.0.1:1")));
        assertEquals(1, saida.codigo());
        assertTrue(saida.texto().contains("Não consegui falar com"), saida.texto());
        assertFalse(saida.texto().contains(semServidor.log.chave()), saida.texto());
        assertFalse(saida.texto().contains("Nada novo"), saida.texto());
    }

    @Test
    void duzentosMegasComPoucaMemoria() throws Exception {
        Maquina maquina = new Maquina(pasta);
        String enchimento = " ".repeat(130);
        long linhas = 0;
        try (var arquivo = Files.newBufferedWriter(maquina.syslog)) {
            for (List<String> bloco : Collections.nCopies(1200, linhas(0, 1000))) {
                for (String linha : bloco) {
                    arquivo.write(linha + enchimento + "\n");
                    linhas++;
                }
            }
        }
        assertTrue(Files.size(maquina.syslog) > 200_000_000, "só " + Files.size(maquina.syslog));
        maquina.enviar();
        assertEquals(linhas, maquina.servidor.quantas(maquina.log));
    }
}
