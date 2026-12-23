package logspec.motor.regra;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.LongStream;
import logspec.motor.ConjuntoRegrasCompilado;
import logspec.motor.agrupamento.Agrupador;
import logspec.motor.leitura.FonteLinhas;
import logspec.motor.leitura.LeitorRegistros;
import logspec.motor.modelo.Severidade;
import logspec.regras.LeitorRegras;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Agrupa e classifica o log de exemplo inteiro. */
class ClassificadorEventosTest {

    private static JsonNode esperado;
    private static List<Evento> eventos;

    @BeforeAll
    static void classificarOExemplo() throws IOException {
        esperado = new ObjectMapper().readTree(Path.of("examples/syslog-orangepi.esperado.json").toFile());
        eventos = new ArrayList<>();
        Agrupador agrupador = new Agrupador(ConjuntoRegrasCompilado.compilar(
                new LeitorRegras().ler(Files.readString(Path.of("examples/orangepi.regras.json")))), eventos::add);
        LeitorRegistros.ler(List.of(FonteLinhas.deArquivo(Path.of("examples/syslog-orangepi.log"))),
                LocalDate.of(2026, 9, 8), agrupador::receber);
        agrupador.concluir();
    }

    @Test
    void contagensPorRegraIguaisAoEsperado() {
        Map<String, Integer> esperadas = new TreeMap<>();
        esperado.get("porRegra").properties().forEach(e -> esperadas.put(e.getKey(), e.getValue().asInt()));

        Map<String, Integer> contagens = new TreeMap<>();
        eventos.stream().filter(Evento::reconhecido).forEach(e -> contagens.merge(e.regra(), 1, Integer::sum));

        assertEquals(esperadas, contagens);
    }

    @Test
    void nenhumaLinhaSePerdeNemSeRepete() {
        List<Long> linhas = eventos.stream().flatMap(e -> e.linhas().stream()).sorted().toList();

        assertEquals(LongStream.rangeClosed(1, esperado.at("/totais/linhas").asLong()).boxed().toList(), linhas);
        assertEquals(esperado.at("/totais/eventos").asInt(), eventos.size());
        assertEquals(esperado.at("/totais/reconhecidos").asLong(), eventos.stream().filter(Evento::reconhecido).count());
    }

    @Test
    void contagensPorSeveridadeIguaisAoEsperado() {
        Map<String, Integer> esperadas = new TreeMap<>();
        esperado.get("porSeveridade").properties().forEach(e -> esperadas.put(e.getKey(), e.getValue().asInt()));

        Map<String, Integer> contagens = new TreeMap<>();
        eventos.forEach(e -> contagens.merge(e.severidade().name(), 1, Integer::sum));

        assertEquals(esperadas, contagens);
    }

    @Test
    void gruposIguaisAoEsperado() {
        ArrayNode grupos = new ObjectMapper().createArrayNode();
        eventos.stream().filter(e -> e.agrupamento() != null).forEach(e -> {
            ObjectNode grupo = grupos.addObject()
                    .put("agrupamento", e.agrupamento())
                    .put("regra", e.regra())
                    .put("severidade", e.severidade().name())
                    .put("de", e.registro().horario().toString())
                    .put("quantidadeLinhas", e.linhas().size());
            // Int, como o Jackson lê do arquivo: os nós de int e de long não são iguais.
            e.linhas().forEach(linha -> grupo.withArray("linhas").add(linha.intValue()));
            e.campos().forEach(grupo.putObject("campos")::put);
            if (e.fechamento() != null) {
                grupo.put("fechamento", e.fechamento().name().toLowerCase(Locale.ROOT));
            }
        });

        assertEquals(esperado.get("grupos"), grupos);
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
