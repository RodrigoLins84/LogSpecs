package logspec.relatorio;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import logspec.motor.modelo.ConjuntoRegras;
import logspec.motor.modelo.Heartbeat;
import logspec.motor.modelo.Regra;
import logspec.motor.modelo.Severidade;
import logspec.relatorio.RelatorioCompacto.FalhaDeHeartbeat;
import logspec.relatorio.RelatorioCompacto.Grupo;
import logspec.relatorio.RelatorioCompacto.NaoReconhecido;

/**
 * O relatório compacto como o modelo o recebe: por extenso, com os nomes das regras e do mais para o menos importante.
 * Não tem linhas do log: de uma mensagem não reconhecida vai só a contagem, e de um evento reconhecido, só os campos
 * que as regras extraem.
 */
public final class RelatorioParaModelo {

    /** Cerca de 2.000 tokens: cabe, com a resposta, no contexto de 4.096 ou mais que o LM Studio abre. */
    static final int MAXIMO_DE_CARACTERES = 6_000;
    private static final int ITENS_POR_SECAO = 10;
    private static final int VALORES = 5;
    private static final int MAXIMO_POR_VALOR = 120;
    private static final int MAXIMO_POR_LINHA = 400;
    private static final String AVISO_DE_CORTE = "(cortado: há mais itens do que cabe aqui)\n";

    private static final DateTimeFormatter HORARIO = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");
    private static final Pattern MARCA = Pattern.compile("<\\s*/?\\s*relatorio\\b[^>]*>?", Pattern.CASE_INSENSITIVE);
    private static final Pattern CONTROLE = Pattern.compile("[\\p{Cc}\\p{Cf}\\u2028\\u2029]+");

    private final RelatorioCompacto relatorio;
    private final Map<String, Regra> regras = new HashMap<>();
    private final Map<String, String> heartbeats;

    private RelatorioParaModelo(RelatorioCompacto relatorio, ConjuntoRegras conjunto) {
        this.relatorio = relatorio;
        conjunto.regras().forEach(r -> regras.put(r.id(), r));
        heartbeats = conjunto.heartbeats().stream().collect(Collectors.toMap(Heartbeat::id, Heartbeat::nome));
    }

    /** @param conjunto as regras usadas na análise */
    public static String escrever(RelatorioCompacto relatorio, ConjuntoRegras conjunto) {
        return new RelatorioParaModelo(relatorio, conjunto).montar();
    }

    private String montar() {
        List<String> linhas = new ArrayList<>(totais());
        secao(linhas, "Falhas de heartbeat (mensagens periódicas que deixaram de aparecer)",
                relatorio.falhasHeartbeat().stream().map(this::falha).toList(), cortados("falhasHeartbeat"));
        secao(linhas, "Rajadas (muitos eventos iguais em pouco tempo)",
                relatorio.rajadas().stream().map(this::rajada).toList(), cortados("rajadas"));
        secao(linhas, "Stack traces, falhas do kernel e outros grupos de linhas", grupos(), cortados("grupos"));
        secao(linhas, "Eventos por regra", porRegra(), 0);
        secao(linhas, "Valores mais comuns", distribuicoes(), 0);
        secao(linhas, "Eventos que nenhuma regra reconheceu, por processo", naoReconhecidos(),
                cortados("naoReconhecidos"));
        return juntar(linhas);
    }

    private List<String> totais() {
        List<String> linhas = new ArrayList<>();
        if (relatorio.periodo() != null) {
            linhas.add("Período do log: " + periodo(relatorio.periodo().de(), relatorio.periodo().ate()));
        }
        RelatorioCompacto.Totais t = relatorio.totais();
        linhas.add("Totais: " + t.linhas() + " linhas, " + t.eventos() + " eventos, " + t.naoReconhecidos()
                + " eventos não reconhecidos");
        linhas.add("Eventos por severidade: " + relatorio.porSeveridade().entrySet().stream()
                .map(e -> e.getKey() + " " + e.getValue()).collect(Collectors.joining(", ")));
        if (relatorio.falhasHeartbeat().isEmpty()) {
            linhas.add("Falhas de heartbeat: nenhuma");
        }
        return linhas;
    }

    private String falha(FalhaDeHeartbeat f) {
        String tipo = switch (f.tipo()) {
            case "interrupcao" -> "parou e depois voltou";
            case "atraso_no_inicio" -> "demorou a começar";
            case "nao_voltou" -> "parou e não voltou até o fim do log";
            case "nunca_ocorreu" -> "nunca apareceu";
            default -> f.tipo();
        };
        return heartbeats.getOrDefault(f.heartbeat(), f.heartbeat()) + campos(f.chave()) + ": " + tipo + ", "
                + periodo(f.de(), f.ate()) + ", " + f.segundos() + " segundos, " + f.ocorrenciasPerdidas()
                + " ocorrências perdidas" + (f.logSemLinhas() ? "; o log inteiro parou nesse período" : "");
    }

    private String rajada(RelatorioCompacto.Rajada r) {
        return r.rajada() + ": " + r.quantidade() + " vezes \"" + nome(r.regra())
                + "\" em " + r.host() + campos(r.campos()) + ", " + periodo(r.de(), r.ate());
    }

    /** Os iguais em uma linha só, porque um log pode ter centenas do mesmo stack trace. */
    private List<String> grupos() {
        record Chave(String regra, Severidade severidade, Map<String, String> campos) {
        }
        Map<Chave, List<Grupo>> iguais = relatorio.grupos().stream().collect(Collectors.groupingBy(
                g -> new Chave(g.regra(), g.severidade(), g.campos()), LinkedHashMap::new, Collectors.toList()));
        return iguais.entrySet().stream()
                .sorted(Comparator.comparing(
                        (Map.Entry<Chave, List<Grupo>> e) -> e.getKey().severidade()).reversed())
                .map(e -> e.getKey().severidade() + " " + nome(e.getKey().regra()) + campos(e.getKey().campos())
                        + ": " + e.getValue().size() + " vezes, a primeira em "
                        + HORARIO.format(e.getValue().getFirst().de()))
                .toList();
    }

    /** Das mais graves para as menos e, entre iguais, das mais frequentes. A severidade do nível varia por evento. */
    private List<String> porRegra() {
        return relatorio.porRegra().entrySet().stream()
                .sorted(Comparator.comparingInt((Map.Entry<String, Long> e) -> gravidade(e.getKey()))
                        .thenComparing(Map.Entry.comparingByValue(Comparator.reverseOrder())))
                .map(e -> {
                    Regra regra = regras.get(e.getKey());
                    String detalhe = regra == null ? "" : " (" + regra.categoria() + ", "
                            + (regra.severidade() == Regra.SeveridadeRegra.DO_NIVEL ? "severidade variável"
                                    : regra.severidade()) + ")";
                    return nome(e.getKey()) + detalhe + ": " + e.getValue();
                }).toList();
    }

    private int gravidade(String id) {
        Regra regra = regras.get(id);
        if (regra == null) {
            return Regra.SeveridadeRegra.values().length;
        }
        // O nível vem do log: pode ser um erro, então fica antes de INFO.
        return switch (regra.severidade()) {
            case CRITICO -> 0;
            case ERRO -> 1;
            case AVISO -> 2;
            case DO_NIVEL -> 3;
            case INFO -> 4;
        };
    }

    private List<String> distribuicoes() {
        List<String> linhas = new ArrayList<>();
        relatorio.distribuicoes().forEach((regra, campos) -> campos.forEach((campo, valores) -> linhas.add(
                nome(regra) + ", " + campo + ": " + valores.entrySet().stream()
                        .sorted(Map.Entry.comparingByValue(Comparator.reverseOrder())).limit(VALORES)
                        .map(v -> reduzir(v.getKey(), MAXIMO_POR_VALOR) + " (" + v.getValue() + " vezes)")
                        .collect(Collectors.joining(", ")))));
        return linhas;
    }

    private List<String> naoReconhecidos() {
        Map<String, List<NaoReconhecido>> porProcesso = relatorio.naoReconhecidos().stream()
                .collect(Collectors.groupingBy(NaoReconhecido::processo, TreeMap::new, Collectors.toList()));
        return porProcesso.entrySet().stream()
                .sorted(Comparator.comparingInt(
                        (Map.Entry<String, List<NaoReconhecido>> e) -> e.getValue().size()).reversed())
                .map(e -> reduzir(e.getKey(), MAXIMO_POR_VALOR) + ": " + severidades(e.getValue()))
                .toList();
    }

    private static String severidades(Collection<NaoReconhecido> eventos) {
        return eventos.stream()
                .collect(Collectors.groupingBy(NaoReconhecido::severidade, TreeMap::new, Collectors.counting()))
                .descendingMap().entrySet().stream()
                .map(e -> e.getKey() + " " + e.getValue()).collect(Collectors.joining(", "));
    }

    private String nome(String regra) {
        if (regra == null) {
            return "sem regra";
        }
        return regras.containsKey(regra) ? regras.get(regra).nome() : regra;
    }

    private static String campos(Map<String, String> campos) {
        return campos.isEmpty() ? "" : " (" + campos.entrySet().stream()
                .map(e -> e.getKey() + "=" + reduzir(e.getValue(), MAXIMO_POR_VALOR))
                .collect(Collectors.joining(", ")) + ")";
    }

    private static String periodo(LocalDateTime de, LocalDateTime ate) {
        return "de " + HORARIO.format(de) + " a " + HORARIO.format(ate);
    }

    private long cortados(String lista) {
        return relatorio.cortados() == null ? 0 : relatorio.cortados().getOrDefault(lista, 0L);
    }

    /** @param fora itens que nem estão no relatório compacto */
    private static void secao(List<String> linhas, String titulo, List<String> itens, long fora) {
        if (itens.isEmpty()) {
            return;
        }
        linhas.add(titulo + ":");
        itens.stream().limit(ITENS_POR_SECAO).forEach(i -> linhas.add("- " + i));
        long resto = Math.max(0, itens.size() - ITENS_POR_SECAO) + fora;
        if (resto > 0) {
            linhas.add("- e mais " + resto);
        }
    }

    private static String juntar(List<String> linhas) {
        StringBuilder texto = new StringBuilder();
        for (String original : linhas) {
            String linha = reduzir(original, MAXIMO_POR_LINHA) + "\n";
            if (texto.length() + linha.length() + AVISO_DE_CORTE.length() > MAXIMO_DE_CARACTERES) {
                return texto.append(AVISO_DE_CORTE).toString();
            }
            texto.append(linha);
        }
        return texto.toString();
    }

    /** Os valores vêm do log: não criam linhas nem fecham o bloco de dados do pedido. */
    private static String reduzir(String valor, int maximo) {
        String limpo = MARCA.matcher(CONTROLE.matcher(valor).replaceAll(" ")).replaceAll("[relatorio]");
        if (limpo.length() <= maximo) {
            return limpo;
        }
        int fim = maximo - 1;
        return limpo.substring(0, Character.isHighSurrogate(limpo.charAt(fim - 1)) ? fim - 1 : fim) + "…";
    }
}
