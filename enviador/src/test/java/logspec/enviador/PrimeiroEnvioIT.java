package logspec.enviador;

import static logspec.enviador.EnvioIT.juntas;
import static logspec.enviador.EnvioIT.linhas;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PrimeiroEnvioIT {

    @TempDir
    Path pasta;

    @Test
    void todosOsArquivosDoMaisAntigoParaOAtual() throws Exception {
        Maquina maquina = comHistorico();
        String saida = maquina.enviar();
        assertTrue(saida.contains("Linhas enviadas: 3700"), saida);
        assertFalse(saida.contains("Aviso"), saida);
        maquina.conferir(linhas(0, 3700));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void interrompidoEmQualquerPagina(boolean gravada) throws Exception {
        int pagina = 1;
        boolean chegou = true;
        while (chegou) {
            Maquina maquina = comHistorico();
            chegou = maquina.enviarEMatar(pagina++, gravada);
            maquina.enviar();
            maquina.conferir(linhas(0, 3700));
        }
        assertEquals(7, pagina - 1, "seriam 6 páginas e uma volta sem interrupção");
    }

    @Test
    void rotacaoNoMeioDoPrimeiroEnvio() throws Exception {
        Maquina maquina = comHistorico();
        assertTrue(maquina.enviarEMatar(3, true));
        for (int i = 3; i >= 2; i--) {
            maquina.renomear(maquina.rotacionado("." + i + ".gz"), maquina.rotacionado("." + (i + 1) + ".gz"));
        }
        maquina.compactar(maquina.rotacionado(".1"));
        maquina.renomear(maquina.rotacionado(".1.gz"), maquina.rotacionado(".2.gz"));
        maquina.renomear(maquina.syslog, maquina.rotacionado(".1"));
        maquina.acrescentar(linhas(3700, 3800));
        maquina.enviar();
        maquina.conferir(linhas(0, 3800));
    }

    @Test
    void duasViradasDeAnoEntreOsArquivos() throws Exception {
        var formato = DateTimeFormatter.ofPattern("MMM ppd HH:mm:ss", Locale.ENGLISH);
        LocalDateTime inicio = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS).minusMonths(26);
        List<LocalDateTime> horarios = Stream.iterate(inicio, d -> d.isBefore(LocalDateTime.now()), d -> d.plusDays(5))
                .toList();
        assertTrue(horarios.stream().map(LocalDateTime::getYear).distinct().count() >= 3);
        List<String> linhas = horarios.stream().map(d -> d.format(formato) + " orangepi app: x").toList();
        Maquina maquina = new Maquina(pasta);
        Arquivos.gravar(maquina.rotacionado(".2.gz"), String.join("\n", linhas.subList(0, 60)) + "\n");
        Arquivos.gravar(maquina.rotacionado(".1"), String.join("\n", linhas.subList(60, 130)) + "\n");
        maquina.acrescentar(linhas.subList(130, linhas.size()));
        maquina.enviar();
        maquina.conferir(linhas);
        assertEquals(horarios.stream().map(d -> d.format(DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss"))).toList(),
                maquina.servidor.horarios(maquina.log));
    }

    @Test
    void gzCorrompidoNaoImpedeOsSeguintes() throws Exception {
        Maquina maquina = comHistorico();
        Arquivos.cortar(maquina.rotacionado(".2.gz"), 0.5);
        String saida = maquina.enviar();
        assertTrue(saida.contains(maquina.rotacionado(".2.gz") + " está corrompido"), saida);
        List<String> gravadas = maquina.servidor.linhas(maquina.log);
        int aproveitadas = gravadas.size() - 1200 - 1000;
        assertTrue(aproveitadas > 300 && aproveitadas < 1500, "aproveitou " + aproveitadas);
        // A última linha antes do estrago vai pela metade.
        assertEquals(juntas(linhas(0, 1200 + aproveitadas - 1), linhas(2700, 3700)),
                juntas(gravadas.subList(0, 1200 + aproveitadas - 1), gravadas.subList(1200 + aproveitadas,
                        gravadas.size())));
        // Não avisa de novo a cada execução.
        maquina.acrescentar(linhas(3700, 3701));
        saida = maquina.enviar();
        assertFalse(saida.contains("Aviso"), saida);
    }

    @Test
    void gzSemNadaParaLer() throws Exception {
        Maquina maquina = comHistorico();
        Files.write(maquina.rotacionado(".3.gz"), new byte[] {0x1F, (byte) 0x8B, 8, 0});
        String saida = maquina.enviar();
        assertTrue(saida.contains(maquina.rotacionado(".3.gz") + " está corrompido desde o início"), saida);
        maquina.conferir(linhas(1200, 3700));
    }

    @Test
    void semNenhumaLinha() throws Exception {
        Maquina maquina = new Maquina(pasta);
        maquina.acrescentar("");
        assertTrue(maquina.enviar().contains("Nada novo"));
        assertFalse(Files.exists(maquina.estado));
        maquina.conferir(List.of());
    }

    /** 3.700 linhas em quatro arquivos: 6 páginas. */
    private Maquina comHistorico() throws Exception {
        Maquina maquina = new Maquina(pasta);
        Arquivos.gravar(maquina.rotacionado(".3.gz"), String.join("\n", linhas(0, 1200)) + "\n");
        Arquivos.gravar(maquina.rotacionado(".2.gz"), String.join("\n", linhas(1200, 2700)) + "\n");
        Arquivos.gravar(maquina.rotacionado(".1"), String.join("\n", linhas(2700, 3600)) + "\n");
        maquina.acrescentar(linhas(3600, 3700));
        return maquina;
    }
}
