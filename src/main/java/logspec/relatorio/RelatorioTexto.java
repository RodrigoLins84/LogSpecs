package logspec.relatorio;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import logspec.motor.heartbeat.FalhaHeartbeat;
import logspec.motor.modelo.Severidade;
import logspec.motor.rajada.RajadaEncontrada;
import logspec.motor.resultado.ResultadoAnalise;
import logspec.motor.resultado.ResultadoAnalise.Grupo;
import logspec.motor.resultado.ResultadoAnalise.Listado;

/**
 * Relatório compacto em texto, do mais para o menos importante, com no máximo {@link #MAXIMO_TOKENS} tokens estimados.
 */
public class RelatorioTexto {

    public static final int MAXIMO_TOKENS = 500;

    private static final int CARACTERES_POR_TOKEN = 4;
    private static final int MAXIMO_CARACTERES = MAXIMO_TOKENS * CARACTERES_POR_TOKEN;
    /** Para uma seção longa não tirar o lugar das seguintes. */
    private static final int ITENS_POR_SECAO = 5;
    private static final int MAXIMO_POR_LINHA = 160;
    private static final String AVISO_DE_CORTE = "(cortado: relatório no tamanho máximo)\n";

    private static final DateTimeFormatter DATA_E_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");
    private static final DateTimeFormatter CURTO = DateTimeFormatter.ofPattern("dd/MM HH:mm:ss");

    public String escrever(ResultadoAnalise r) {
        List<String> linhas = new ArrayList<>(totais(r));
        Map<Boolean, List<Listado>> listados = r.listados().stream()
                .sorted(Comparator.comparing(Listado::severidade).reversed())
                .collect(Collectors.partitioningBy(l -> l.severidade() == Severidade.CRITICO));
        secao(linhas, "Falhas críticas", listados.get(true).stream().map(RelatorioTexto::listado).toList(), 0);
        secao(linhas, "Heartbeats", r.falhasHeartbeat().stream().map(RelatorioTexto::falha).toList(),
                cortados(r, "falhasHeartbeat"));
        secao(linhas, "Grupos", grupos(r.grupos()), 0);
        if (cortados(r, "grupos") > 0) {
            linhas.add("- fora da contagem acima: " + cortados(r, "grupos") + " grupos");
        }
        secao(linhas, "Rajadas", r.rajadas().stream().map(RelatorioTexto::rajada).toList(), cortados(r, "rajadas"));
        secao(linhas, "Listados", listados.get(false).stream().map(RelatorioTexto::listado).toList(), 0);
        if (cortados(r, "listados") > 0) {
            linhas.add("- fora das listas de frases: " + cortados(r, "listados") + " eventos");
        }
        secao(linhas, "Distribuições", distribuicoes(r), 0);
        secao(linhas, "Não reconhecidos", r.naoReconhecidos().stream()
                .map(n -> n.severidade() + " " + n.processo() + ": " + n.mensagem()
                        + (n.repeticoes() > 1 ? " (repetida " + n.repeticoes() + "x)" : ""))
                .toList(), cortados(r, "naoReconhecidos"));
        return juntar(linhas);
    }

    private static List<String> totais(ResultadoAnalise r) {
        List<String> linhas = new ArrayList<>();
        ResultadoAnalise.Totais t = r.totais();
        linhas.add("Linhas: " + t.linhas() + "; eventos: " + t.eventos() + "; não reconhecidos: " + t.naoReconhecidos()
                + "; linhas sem cabeçalho: " + t.linhasSemCabecalho());
        if (r.periodo() != null) {
            linhas.add("Período: " + DATA_E_HORA.format(r.periodo().de()) + " a "
                    + DATA_E_HORA.format(r.periodo().ate()));
        }
        linhas.add("Severidades: " + r.porSeveridade().entrySet().stream()
                .map(e -> e.getKey() + " " + e.getValue()).collect(Collectors.joining(", ")));
        return linhas;
    }

    private static String listado(Listado l) {
        return l.severidade() + " " + (l.regra() == null ? "sem regra" : l.regra()) + ": " + l.frase()
                + " (" + l.quantidade() + "x, desde " + CURTO.format(l.primeiro()) + ")";
    }

    private static String falha(FalhaHeartbeat f) {
        return f.heartbeat() + " " + f.tipo().name().toLowerCase(Locale.ROOT)
                + (f.chave().isEmpty() ? "" : " " + campos(f.chave()))
                + ", " + periodo(f.de(), f.ate()) + ", " + f.segundos() + " s, "
                + f.ocorrenciasPerdidas() + " perdidas" + (f.logSemLinhas() ? ", log sem linhas" : "");
    }

    private static String rajada(RajadaEncontrada j) {
        return j.rajada() + ": " + j.quantidade() + "x " + j.regra() + " em " + j.host()
                + (j.campos().isEmpty() ? "" : " " + campos(j.campos())) + ", " + periodo(j.de(), j.ate());
    }

    /** Uma linha por agrupamento e regra, porque um log pode ter centenas de stack traces iguais. */
    private static List<String> grupos(List<Grupo> grupos) {
        Map<String, List<Grupo>> porTipo = grupos.stream().collect(Collectors.groupingBy(
                g -> g.agrupamento() + "/" + (g.regra() == null ? "sem regra" : g.regra()),
                LinkedHashMap::new, Collectors.toList()));
        return porTipo.entrySet().stream()
                .map(e -> e.getKey() + ": " + e.getValue().size() + "x, "
                        + e.getValue().stream().mapToInt(Grupo::quantidadeLinhas).sum() + " linhas, desde "
                        + CURTO.format(e.getValue().getFirst().de()))
                .toList();
    }

    private static List<String> distribuicoes(ResultadoAnalise r) {
        List<String> linhas = new ArrayList<>();
        r.distribuicoes().forEach((regra, campos) -> campos.forEach((campo, valores) -> {
            long fora = valores.values().stream().skip(ITENS_POR_SECAO).mapToLong(Long::longValue).sum()
                    + cortados(r, "distribuicoes." + regra);
            linhas.add(regra + "." + campo + ": " + valores.entrySet().stream().limit(ITENS_POR_SECAO)
                    .map(e -> e.getKey() + " (" + e.getValue() + "x)").collect(Collectors.joining(", "))
                    + (fora > 0 ? ", outros (" + fora + "x)" : ""));
        }));
        return linhas;
    }

    private static String campos(Map<String, String> campos) {
        return campos.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue()).collect(Collectors.joining(" "));
    }

    private static String periodo(LocalDateTime de, LocalDateTime ate) {
        return CURTO.format(de) + " a " + CURTO.format(ate);
    }

    private static long cortados(ResultadoAnalise r, String lista) {
        return r.cortados().getOrDefault(lista, 0L);
    }

    /** @param fora itens que nem chegaram ao resultado */
    private static void secao(List<String> linhas, String titulo, List<String> itens, long fora) {
        if (itens.isEmpty()) {
            return;
        }
        linhas.add(titulo + ":");
        itens.stream().limit(ITENS_POR_SECAO).forEach(i -> linhas.add("- " + i));
        long resto = Math.max(0, itens.size() - ITENS_POR_SECAO) + fora;
        if (resto > 0) {
            linhas.add("- mais " + resto);
        }
    }

    private static String juntar(List<String> linhas) {
        StringBuilder texto = new StringBuilder();
        for (int i = 0; i < linhas.size(); i++) {
            String linha = arrumar(linhas.get(i)) + "\n";
            int reserva = i == linhas.size() - 1 ? 0 : AVISO_DE_CORTE.length();
            if (texto.length() + linha.length() + reserva > MAXIMO_CARACTERES) {
                return texto.append(AVISO_DE_CORTE).toString();
            }
            texto.append(linha);
        }
        return texto.toString();
    }

    /** O conteúdo vem do log: sem caracteres de controle, ele não cria linhas nem muda o terminal. */
    private static String arrumar(String linha) {
        String limpa = linha.replaceAll("[\\p{Cc}\\p{Cf}\\u2028\\u2029]+", " ");
        if (limpa.length() <= MAXIMO_POR_LINHA) {
            return limpa;
        }
        int fim = MAXIMO_POR_LINHA - 1;
        return limpa.substring(0, Character.isHighSurrogate(limpa.charAt(fim - 1)) ? fim - 1 : fim) + "…";
    }
}
