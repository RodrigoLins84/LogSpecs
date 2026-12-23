package logspec.motor.leitura;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class LeitorRegistrosTest {

    private static final LocalDate REFERENCIA = LocalDate.of(2026, 9, 8);

    private final List<Registro> registros = new ArrayList<>();

    @Test
    void leOCabecalhoTradicional() throws IOException {
        ler(REFERENCIA, "Sep  7 21:40:01 orangepi CRON[4720]: (root) CMD (/a.sh)", "Sep 07 21:40:02 orangepi kernel: [1.5] eth0: up");

        assertEquals(new Registro(0, 1, LocalDateTime.of(2026, 9, 7, 21, 40, 1), "orangepi", "CRON", "4720",
                "(root) CMD (/a.sh)", 1, List.of()), registros.get(0));
        assertEquals("kernel", registros.get(1).processo());
        assertNull(registros.get(1).pid());
        assertEquals("[1.5] eth0: up", registros.get(1).corpo());
    }

    @Test
    void leOCabecalhoIsoEDescartaODeslocamento() throws IOException {
        ler(REFERENCIA, "2020-02-29T21:40:01.101532-03:00 h p[1]: a", "2020-02-29T21:40:02Z h p: b", "2020-02-29T21:40:03 h p: c");

        assertEquals(List.of(
                LocalDateTime.of(2020, 2, 29, 21, 40, 1, 101_532_000),
                LocalDateTime.of(2020, 2, 29, 21, 40, 2),
                LocalDateTime.of(2020, 2, 29, 21, 40, 3)), horarios());
    }

    @Test
    void misturaDeFormatosNaoAfetaOAno() throws IOException {
        ler(REFERENCIA, "Aug  1 00:00:00 h p: a", "2020-01-01T00:00:00Z h p: b", "Sep  1 00:00:00 h p: c");

        assertEquals(List.of(2026, 2020, 2026), anos());
    }

    @Test
    void viradaDeAnoDoExemplo() throws IOException {
        LeitorRegistros.ler(List.of(FonteLinhas.deArquivo(Path.of("examples/syslog-virada-de-ano.log"))),
                LocalDate.of(2027, 1, 2), registros::add);

        assertEquals(List.of(2026, 2026, 2027), anos());
    }

    @Test
    void viradaEntreArquivos() throws IOException {
        ResumoLeitura resumo = LeitorRegistros.ler(
                List.of(Fontes.texto("Dec 31 23:59:59 h p: a"), Fontes.texto("Jan  1 00:00:00 h p: b")),
                LocalDate.of(2027, 1, 2), registros::add);

        assertEquals(List.of(2026, 2027), anos());
        assertEquals(List.of(0, 1), registros.stream().map(Registro::arquivo).toList());
        assertEquals(new ResumoLeitura(2, 0), resumo);
    }

    @Test
    void relogioQueVoltaNaViradaNaoContaDoisAnos() throws IOException {
        ler(LocalDate.of(2027, 1, 2), "Dec 31 23:59:59 h p: a", "Jan  1 00:00:00 h p: b",
                "Dec 31 23:59:59 h p: c", "Jan  1 00:00:01 h p: d");

        assertEquals(List.of(2026, 2027, 2026, 2027), anos());
    }

    @Test
    void ultimaLinhaPodePassarUmDiaDaReferencia() throws IOException {
        ler(REFERENCIA, "Sep  9 00:00:00 h p: a");
        ler(REFERENCIA, "Sep 10 00:00:00 h p: b");
        ler(LocalDate.of(2026, 12, 31), "Jan  1 00:00:00 h p: c");

        assertEquals(List.of(2026, 2025, 2027), anos());
    }

    @Test
    void quedaDeSeisMesesOuMenosNaoEVirada() throws IOException {
        ler(REFERENCIA, "Jul  1 00:00:00 h p: a", "Jan  1 00:00:00 h p: b");
        ler(REFERENCIA, "Aug  1 00:00:00 h p: a", "Jan  1 00:00:00 h p: b");

        assertEquals(List.of(2026, 2026, 2025, 2026), anos());
    }

    @Test
    void diaBissextoEscolheUmAnoPossivel() throws IOException {
        ler(REFERENCIA, "Feb 29 10:00:00 h p: a", "Mar  1 10:00:00 h p: b");

        assertEquals(List.of(2024, 2024), anos());
    }

    @Test
    void diaBissextoImpossivelViraContinuacao() throws IOException {
        // Dois 29/02 em anos seguidos: nenhum ano inicial serve para os dois.
        ResumoLeitura resumo = ler(REFERENCIA, "Feb 28 10:00:00 h p: a", "Feb 29 10:00:00 h p: b",
                "Jul  1 10:00:00 h p: c", "Dec  1 10:00:00 h p: d", "Feb 29 10:00:00 h p: e");

        assertEquals(new ResumoLeitura(5, 0), resumo);
        assertEquals(List.of("a", "c", "d"), registros.stream().map(Registro::corpo).toList());
        assertEquals(List.of(1, 0, 1), registros.stream().map(r -> r.continuacoes().size()).toList());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "\tat a.b.C(C.java:1)",
        "Sep 31 10:00:00 h p: data impossível",
        "Xyz 10 10:00:00 h p: mês impossível",
        "Sep  7 25:00:00 h p: hora impossível",
        "2026-13-01T00:00:00Z h p: mês impossível",
        "Sep  7 10:00:00 h sem dois pontos"
    })
    void linhaSemCabecalhoJuntaSeAoRegistroAnterior(String linha) throws IOException {
        ResumoLeitura resumo = ler(REFERENCIA, linha, "Sep  7 10:00:00 h p: a", linha, "", "Sep  7 10:00:01 h p: b");

        assertEquals(new ResumoLeitura(4, 1), resumo);
        assertEquals(List.of(new Linha(0, 3, linha)), registros.get(0).continuacoes());
        assertEquals(List.of(), registros.get(1).continuacoes());
    }

    @Test
    void mensagemRepetida() throws IOException {
        ler(REFERENCIA,
                "Sep  7 10:00:00 h sshd[1]: message repeated 3 times: [ Failed [x] for root]",
                "Sep  7 10:00:00 h sshd[1]: message repeated muitas times: [ a]",
                "Sep  7 10:00:00 h sshd[1]: message repeated 99999999999 times: [ a]");

        assertEquals("Failed [x] for root", registros.get(0).corpo());
        assertEquals(List.of(3, 1, 1), registros.stream().map(Registro::repeticoes).toList());
        assertEquals("message repeated muitas times: [ a]", registros.get(1).corpo());
    }

    @Test
    void corpoComSeparadorDeLinhaUnicodeContinuaInteiro() throws IOException {
        ler(REFERENCIA, "Sep  7 10:00:00 h p: a\u2028b");

        assertEquals("a\u2028b", registros.get(0).corpo());
    }

    @Test
    void leOExemploInteiroSemPerderLinhas() throws IOException {
        ResumoLeitura resumo = LeitorRegistros.ler(
                List.of(FonteLinhas.deArquivo(Path.of("examples/syslog-orangepi.log"))), REFERENCIA, registros::add);

        assertEquals(new ResumoLeitura(275, 0), resumo);
        assertEquals(275, registros.size());
        assertEquals(LocalDateTime.of(2026, 9, 7, 21, 40, 1), registros.get(0).horario());
        assertEquals(LocalDateTime.of(2026, 9, 7, 22, 9, 59), registros.get(274).horario());
        assertEquals("Failed password for root from 10.0.0.9 port 51122 ssh2", registros.get(274).corpo());
        assertEquals(3, registros.get(274).repeticoes());
    }

    private ResumoLeitura ler(LocalDate referencia, String... linhas) throws IOException {
        return LeitorRegistros.ler(List.of(Fontes.texto(linhas)), referencia, registros::add);
    }

    private List<Integer> anos() {
        return registros.stream().map(r -> r.horario().getYear()).toList();
    }

    private List<LocalDateTime> horarios() {
        return registros.stream().map(Registro::horario).toList();
    }
}
