package logspec.assistente;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import logspec.analise.ConsultaEventos.EventoResumido;
import logspec.motor.modelo.Agrupamento;
import logspec.motor.modelo.Trecho;
import logspec.motor.padrao.CompiladorPadrao;
import logspec.regras.LeitorRegras;
import logspec.regras.TestadorRegras;
import logspec.regras.ValidacaoRegras;

/**
 * Monta um agrupamento a partir de linhas que o usuário disse serem do mesmo grupo, sem o modelo de linguagem. Parte
 * dos agrupamentos de stack trace Java e de falha do kernel do conjunto de exemplo ou, se nenhum servir, de um rascunho
 * com o começo de cada linha.
 */
final class MontadorDeGrupo {

    private static final String EXEMPLO = "/examples/orangepi.regras.json";
    private static final Pronto JAVA = pronto("stack_trace_java");
    private static final Pronto KERNEL = pronto("falha_kernel");
    private static final int INTERVALO_MINIMO = 2;
    private static final int INTERVALO_MAXIMO = 3_600;
    /** Até a primeira parte que costuma mudar: um número ou o valor depois de {@code =} e {@code :}. */
    private static final Pattern COMECO = Pattern.compile("^(\\s*)((?:[^\\s\\d=:]+ ?){0,3}[=:]?)");

    private MontadorDeGrupo() {
    }

    private record Pronto(ObjectNode json, Agrupamento agrupamento) {
    }

    /** @param erros por que as linhas não viram um evento só com este agrupamento; vazio se viram */
    record Grupo(ObjectNode agrupamento, List<String> erros) {
    }

    /**
     * @param conjunto regras em que o agrupamento entraria, no fim da lista
     * @param eventos da mesma origem, na ordem do log; o primeiro abre o grupo
     * @param linhas originais dos eventos
     */
    static Grupo montar(ObjectNode conjunto, List<EventoResumido> eventos, List<String> linhas,
            LocalDate dataReferencia) {
        ObjectNode agrupamento = escolher(eventos);
        Set<String> ids = Set.copyOf(conjunto.withArray("agrupamentos").findValuesAsText("id"));
        agrupamento.put("id", ConversorDeSugestao.livre(agrupamento.get("id").asText(), ids::contains));
        agrupamento.putArray("processos").add(eventos.getFirst().processo());
        int intervalo = Math.max(agrupamento.path("intervaloMaxSegundos").asInt(INTERVALO_MINIMO), espera(eventos));
        agrupamento.put("intervaloMaxSegundos", Math.min(intervalo, INTERVALO_MAXIMO));
        return new Grupo(agrupamento, conferir(conjunto, agrupamento, eventos.getFirst(), linhas, dataReferencia));
    }

    /** As mesmas regras com mais este agrupamento. */
    static ObjectNode com(ObjectNode conjunto, ObjectNode agrupamento) {
        ObjectNode novo = conjunto.deepCopy();
        novo.withArray("agrupamentos").add(agrupamento);
        return novo;
    }

    private static ObjectNode escolher(List<EventoResumido> eventos) {
        EventoResumido primeiro = eventos.getFirst();
        List<EventoResumido> outros = eventos.subList(1, eventos.size());
        if (casaAlgum(KERNEL.agrupamento().inicio(), primeiro.mensagem())) {
            return KERNEL.json().deepCopy();
        }
        // Uma linha com cabeçalho interno nunca é continuação.
        if (outros.stream().anyMatch(e -> e.cabecalhoInterno() != null)) {
            ObjectNode novo = rascunho(primeiro, "inicio_fim");
            novo.putArray("inicio").add(trecho(primeiro.mensagem()));
            novo.putArray("fim").add(trecho(eventos.getLast().mensagem()));
            return novo;
        }
        ObjectNode java = java(primeiro, outros);
        if (java != null) {
            return java;
        }
        ObjectNode novo = rascunho(primeiro, "continuacao");
        Set<JsonNode> trechos = new LinkedHashSet<>();
        outros.forEach(e -> trechos.add(trecho(e.mensagem())));
        novo.putArray("continuacao").addAll(trechos);
        return novo;
    }

    /** @return nulo se as linhas não forem de um stack trace */
    private static ObjectNode java(EventoResumido primeiro, List<EventoResumido> outros) {
        ObjectNode json = JAVA.json().deepCopy();
        ArrayNode trechos = json.withArray("continuacao");
        List<Trecho> usados = new ArrayList<>(JAVA.agrupamento().continuacao());
        for (int i = usados.size() - 1; i >= 0; i--) {
            // Uma exceção sem nada antes do nome dela abriria o grupo e, ao mesmo tempo, continuaria o anterior.
            if (primeiro.cabecalhoInterno() == null && casa(usados.get(i), primeiro.mensagem())) {
                usados.remove(i);
                trechos.remove(i);
            }
        }
        return outros.stream().allMatch(e -> casaAlgum(usados, e.mensagem())) ? json : null;
    }

    private static ObjectNode rascunho(EventoResumido primeiro, String modo) {
        String processo = ConversorDeSugestao.nome(primeiro.processo(), 40);
        ObjectNode novo = new ObjectMapper().createObjectNode();
        novo.put("id", processo.isEmpty() ? "grupo" : "grupo_" + processo);
        novo.putArray("processos");
        return novo.put("modo", modo).put("maxLinhas", 500).put("intervaloMaxSegundos", INTERVALO_MINIMO);
    }

    /** O começo fixo da linha. Se ela já começar por um número, a variável o guarda. */
    private static ObjectNode trecho(String mensagem) {
        ObjectNode trecho = new ObjectMapper().createObjectNode().put("casar", "inicio");
        ArrayNode padrao = trecho.putArray("padrao");
        Matcher comeco = COMECO.matcher(mensagem);
        String fixo = comeco.find() ? comeco.group(2) : "";
        if (comeco.end(1) > 0) {
            padrao.addObject().put("tipo", "espaco");
        }
        if (!fixo.isBlank()) {
            padrao.addObject().put("tipo", "fixo").put("texto", fixo);
        } else if (mensagem.length() > comeco.end() && Character.isDigit(mensagem.charAt(comeco.end()))) {
            padrao.addObject().put("tipo", "variavel").put("nome", "numero").put("formato", "inteiro");
        } else if (padrao.isEmpty()) {
            padrao.addObject().put("tipo", "variavel").put("nome", "trecho").put("formato", "caminho");
        }
        return trecho;
    }

    private static int espera(List<EventoResumido> eventos) {
        long maior = 0;
        for (int i = 1; i < eventos.size(); i++) {
            Duration entre = Duration.between(eventos.get(i - 1).ocorridoEm(), eventos.get(i).ocorridoEm()).abs();
            maior = Math.max(maior, entre.plusMillis(999).toSeconds());
        }
        return (int) Math.min(maior, INTERVALO_MAXIMO);
    }

    /** Com o motor: o que vale é ele juntar as linhas, e não o rascunho parecer certo. */
    private static List<String> conferir(ObjectNode conjunto, ObjectNode agrupamento, EventoResumido primeiro,
            List<String> linhas, LocalDate dataReferencia) {
        ValidacaoRegras.Resultado regras = new ValidacaoRegras().validar(com(conjunto, agrupamento).toString());
        if (!regras.valido()) {
            return regras.problemas().stream().filter(p -> !p.aviso())
                    .map(p -> "Agrupamento: " + p.caminho() + ": " + p.mensagem()).toList();
        }
        List<String> erros = new ArrayList<>();
        Agrupamento novo = regras.conjunto().agrupamentos().getLast();
        if (primeiro.cabecalhoInterno() == null && casaAlgum(novo.continuacao(), primeiro.mensagem())) {
            erros.add("Agrupamento: a primeira linha também casa com um trecho de continuação, então ela se juntaria à"
                    + " linha anterior. Deixe os trechos mais específicos");
        }
        TestadorRegras.Teste teste = TestadorRegras.testar(regras.conjunto(), linhas, dataReferencia, null);
        TestadorRegras.EventoTestado grupo = teste.eventos().getFirst();
        int fora = teste.linhas().size() - grupo.linhas().size();
        if (grupo.agrupamento() != null && !grupo.agrupamento().equals(novo.id())) {
            erros.add("Agrupamento: \"" + grupo.agrupamento() + "\", da versão mais nova, já junta estas linhas");
        } else if (fora > 0) {
            erros.add("Agrupamento: " + (fora == 1 ? "1 linha escolhida ficou" : fora + " linhas escolhidas ficaram")
                    + " fora do grupo, a partir da " + primeiraFora(teste, grupo) + "ª da lista");
        }
        return erros;
    }

    private static long primeiraFora(TestadorRegras.Teste teste, TestadorRegras.EventoTestado grupo) {
        return teste.linhas().stream().map(TestadorRegras.LinhaTestada::numero)
                .filter(n -> !grupo.linhas().contains(n)).findFirst().orElseThrow();
    }

    private static boolean casaAlgum(List<Trecho> trechos, String texto) {
        return trechos.stream().anyMatch(t -> casa(t, texto));
    }

    private static boolean casa(Trecho trecho, String texto) {
        return CompiladorPadrao.compilar(trecho.padrao(), trecho.casar()).casar(texto).isPresent();
    }

    private static Pronto pronto(String id) {
        try (InputStream entrada = MontadorDeGrupo.class.getResourceAsStream(EXEMPLO)) {
            if (entrada == null) {
                throw new IllegalStateException("O conjunto de exemplo não está no classpath");
            }
            String texto = new String(entrada.readAllBytes(), StandardCharsets.UTF_8);
            JsonNode agrupamentos = new ObjectMapper().readTree(texto).get("agrupamentos");
            List<Agrupamento> lidos = new LeitorRegras().ler(texto).agrupamentos();
            for (int i = 0; i < lidos.size(); i++) {
                if (lidos.get(i).id().equals(id)) {
                    return new Pronto((ObjectNode) agrupamentos.get(i), lidos.get(i));
                }
            }
            throw new IllegalStateException("O conjunto de exemplo não tem o agrupamento " + id);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
