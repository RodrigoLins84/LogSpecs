package logspec.motor.regra;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import logspec.motor.ConjuntoRegrasCompilado;
import logspec.motor.leitura.FonteLinhas;
import logspec.motor.leitura.LeitorRegistros;
import logspec.motor.modelo.Severidade;
import logspec.regras.LeitorRegras;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Classifica o log de exemplo inteiro, ainda sem agrupamento (sprint 3). */
class ClassificadorEventosTest {

    private static final List<String> DEPENDEM_DE_AGRUPAMENTO = List.of("excecao_java", "kernel_falha");

    private static JsonNode esperado;
    private static List<Evento> eventos;

    @BeforeAll
    static void classificarOExemplo() throws IOException {
        esperado = new ObjectMapper().readTree(Path.of("examples/syslog-orangepi.esperado.json").toFile());
        ClassificadorEventos classificador = new ClassificadorEventos(ConjuntoRegrasCompilado.compilar(
                new LeitorRegras().ler(Files.readString(Path.of("examples/orangepi.regras.json")))));
        eventos = new ArrayList<>();
        LeitorRegistros.ler(List.of(FonteLinhas.deArquivo(Path.of("examples/syslog-orangepi.log"))),
                LocalDate.of(2026, 9, 8), registro -> eventos.add(classificador.classificar(registro)));
    }

    @Test
    void contagensPorRegraIguaisAoEsperado() {
        Map<String, Integer> esperadas = new TreeMap<>();
        esperado.get("porRegra").properties().forEach(e -> esperadas.put(e.getKey(), e.getValue().asInt()));
        esperadas.keySet().removeAll(DEPENDEM_DE_AGRUPAMENTO);

        Map<String, Integer> contagens = new TreeMap<>();
        eventos.stream().filter(Evento::reconhecido).forEach(e -> contagens.merge(e.regra(), 1, Integer::sum));

        assertEquals(esperadas, contagens);
    }

    @Test
    void nenhumRegistroSePerde() {
        assertEquals(esperado.at("/totais/linhas").asInt(), eventos.size());
    }

    @Test
    void failOverNaoViraErro() {
        List<Evento> failover = eventos.stream().filter(e -> e.mensagem().contains("Regras do fail Over atualizadas")).toList();

        assertEquals(50, failover.size());
        assertTrue(failover.stream().allMatch(e -> e.severidade() == Severidade.INFO));
        assertTrue(failover.stream().allMatch(e -> e.regra().equals("failover_atualizado")));
    }

    @Test
    void asLinhasNaoReconhecidasDoEsperado() {
        for (JsonNode linha : esperado.get("naoReconhecidos")) {
            Evento evento = daLinha(linha.get("linha").asLong());

            assertFalse(evento.reconhecido());
            assertEquals("NAO_RECONHECIDO", evento.categoria());
            assertEquals(linha.get("processo").asText(), evento.registro().processo());
            assertEquals(linha.get("severidade").asText(), evento.severidade().name());
            assertEquals(linha.get("repeticoes").asInt(), evento.registro().repeticoes());
            assertEquals(linha.get("mensagem").asText(), evento.mensagem());
            assertEquals(Map.of(), evento.campos());
        }
    }

    @Test
    void warnDoNetworkManagerFicaNaoReconhecidoComAviso() {
        Evento evento = daLinha(191);

        assertEquals("warn", evento.nivel());
        assertEquals("NAO_RECONHECIDO", evento.categoria());
        assertEquals(Severidade.AVISO, evento.severidade());
    }

    @Test
    void guardaOsCamposDaRegra() {
        Evento evento = daLinha(1);

        assertEquals("METRICA", evento.categoria());
        assertEquals(Map.of("valor", "48", "pino", "13"), evento.campos());
    }

    private static Evento daLinha(long linha) {
        return eventos.stream().filter(e -> e.registro().linha() == linha).findFirst().orElseThrow();
    }
}
