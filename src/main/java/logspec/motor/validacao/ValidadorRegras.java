package logspec.motor.validacao;

import static logspec.motor.validacao.Problema.Codigo.HEARTBEAT_REGRA_INATIVA;
import static logspec.motor.validacao.Problema.Codigo.ID_REPETIDO;
import static logspec.motor.validacao.Problema.Codigo.PADRAO_SEM_ANCORA;
import static logspec.motor.validacao.Problema.Codigo.REFERENCIA_INEXISTENTE;
import static logspec.motor.validacao.Problema.Codigo.REGRA_ENCOBERTA;
import static logspec.motor.validacao.Problema.Codigo.VARIAVEL_REPETIDA;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import logspec.motor.modelo.Agrupamento;
import logspec.motor.modelo.CabecalhoInterno;
import logspec.motor.modelo.Casar;
import logspec.motor.modelo.ConjuntoRegras;
import logspec.motor.modelo.Elemento;
import logspec.motor.modelo.Formato;
import logspec.motor.modelo.Heartbeat;
import logspec.motor.modelo.Rajada;
import logspec.motor.modelo.Regra;
import logspec.motor.modelo.Trecho;

/** Validações que o schema não alcança: a tabela de códigos de {@code docs/02-regras-json.md}. */
public final class ValidadorRegras {

    private static final Pattern VARIAVEL_DA_FRASE = Pattern.compile("\\{([^{}]*)}");

    private final ConjuntoRegras conjunto;
    private final Map<String, CabecalhoInterno> cabecalhos;
    private final Map<String, Agrupamento> agrupamentos;
    private final Map<String, Regra> regras;
    private final List<Problema> problemas = new ArrayList<>();

    private ValidadorRegras(ConjuntoRegras conjunto) {
        this.conjunto = conjunto;
        this.cabecalhos = porId("cabecalhosInternos", conjunto.cabecalhosInternos(), CabecalhoInterno::id);
        this.agrupamentos = porId("agrupamentos", conjunto.agrupamentos(), Agrupamento::id);
        this.regras = porId("regras", conjunto.regras(), Regra::id);
        porId("heartbeats", conjunto.heartbeats(), Heartbeat::id);
        porId("rajadas", conjunto.rajadas(), Rajada::id);
    }

    /** Devolve todos os problemas, inclusive avisos. O conjunto já deve seguir o schema. */
    public static List<Problema> validar(ConjuntoRegras conjunto) {
        ValidadorRegras validador = new ValidadorRegras(conjunto);
        validador.cabecalhos();
        validador.agrupamentos();
        validador.regras();
        validador.heartbeats();
        validador.regrasEncobertas();
        return List.copyOf(validador.problemas);
    }

    /** Índice por id. Se houver repetidos, vale o primeiro. */
    private <T> Map<String, T> porId(String lista, List<T> itens, Function<T, String> id) {
        Map<String, T> indice = new HashMap<>();
        for (int i = 0; i < itens.size(); i++) {
            if (indice.putIfAbsent(id.apply(itens.get(i)), itens.get(i)) != null) {
                problema(lista + "[" + i + "].id", ID_REPETIDO,
                        "Já existe outro item com o id \"" + id.apply(itens.get(i)) + "\" nesta lista");
            }
        }
        return indice;
    }

    private void cabecalhos() {
        for (int i = 0; i < conjunto.cabecalhosInternos().size(); i++) {
            CabecalhoInterno cabecalho = conjunto.cabecalhosInternos().get(i);
            String caminho = "cabecalhosInternos[" + i + "]";
            Set<String> variaveis = variaveis(caminho + ".padrao", cabecalho.padrao());
            if (cabecalho.campoNivel() != null) {
                exigirVariavel(caminho + ".campoNivel", cabecalho.campoNivel(), variaveis);
            }
        }
    }

    private void agrupamentos() {
        for (int i = 0; i < conjunto.agrupamentos().size(); i++) {
            Agrupamento agrupamento = conjunto.agrupamentos().get(i);
            String caminho = "agrupamentos[" + i + "]";
            trechos(caminho + ".continuacao", agrupamento.continuacao());
            trechos(caminho + ".inicio", agrupamento.inicio());
            trechos(caminho + ".fim", agrupamento.fim());
        }
    }

    private void trechos(String caminho, List<Trecho> trechos) {
        for (int i = 0; i < trechos.size(); i++) {
            String padrao = caminho + "[" + i + "].padrao";
            variaveis(padrao, trechos.get(i).padrao());
            exigirAncora(padrao, trechos.get(i).casar(), trechos.get(i).padrao());
        }
    }

    private void regras() {
        for (int i = 0; i < conjunto.regras().size(); i++) {
            Regra regra = conjunto.regras().get(i);
            String caminho = "regras[" + i + "]";
            Set<String> variaveis = variaveis(caminho + ".padrao", regra.padrao());
            exigirAncora(caminho + ".padrao", regra.casar(), regra.padrao());

            String cabecalho = regra.quando().cabecalhoInterno();
            if (cabecalho != null && !cabecalhos.containsKey(cabecalho)) {
                problema(caminho + ".quando.cabecalhoInterno", REFERENCIA_INEXISTENTE,
                        "Não existe cabeçalho interno com o id \"" + cabecalho + "\"");
            }
            String agrupamento = regra.quando().agrupamento();
            if (agrupamento != null && !agrupamentos.containsKey(agrupamento)) {
                problema(caminho + ".quando.agrupamento", REFERENCIA_INEXISTENTE,
                        "Não existe agrupamento com o id \"" + agrupamento + "\"");
                // Sem o agrupamento não dá para saber quais variáveis a regra teria.
                continue;
            }
            variaveis.addAll(variaveisDoAgrupamento(regra));
            relatorio(caminho + ".relatorio", regra.relatorio(), variaveis);
        }
    }

    private void relatorio(String caminho, Regra.Relatorio relatorio, Set<String> variaveis) {
        if (relatorio.campo() != null) {
            exigirVariavel(caminho + ".campo", relatorio.campo(), variaveis);
        }
        if (relatorio.frase() != null) {
            Matcher usadas = VARIAVEL_DA_FRASE.matcher(relatorio.frase());
            Set<String> conferidas = new HashSet<>();
            while (usadas.find()) {
                if (conferidas.add(usadas.group(1))) {
                    exigirVariavel(caminho + ".frase", usadas.group(1), variaveis);
                }
            }
        }
    }

    private void heartbeats() {
        for (int i = 0; i < conjunto.heartbeats().size(); i++) {
            Heartbeat heartbeat = conjunto.heartbeats().get(i);
            String caminho = "heartbeats[" + i + "]";
            Regra regra = regras.get(heartbeat.regra());
            if (regra == null) {
                problema(caminho + ".regra", REFERENCIA_INEXISTENTE,
                        "Não existe regra com o id \"" + heartbeat.regra() + "\"");
                continue;
            }
            if (!regra.ativa()) {
                problema(caminho + ".regra", HEARTBEAT_REGRA_INATIVA,
                        "A regra \"" + regra.id() + "\" está desativada, então este heartbeat nunca teria ocorrências");
            }
            if (regra.quando().agrupamento() != null && !agrupamentos.containsKey(regra.quando().agrupamento())) {
                continue;
            }
            Set<String> variaveis = new HashSet<>(variaveisDoAgrupamento(regra));
            percorrer("", regra.padrao(), (local, nome) -> variaveis.add(nome));
            for (int c = 0; c < heartbeat.chave().size(); c++) {
                exigirVariavel(caminho + ".chave[" + c + "]", heartbeat.chave().get(c), variaveis);
            }
        }
    }

    /** Segue a ordem em que as regras são testadas, sem as inativas. */
    private void regrasEncobertas() {
        List<Regra> lista = conjunto.regras();
        List<Integer> ordem = IntStream.range(0, lista.size()).boxed()
                .filter(i -> lista.get(i).ativa())
                .sorted(Comparator.comparing(i -> lista.get(i).prioridade()))
                .toList();
        for (int depois = 1; depois < ordem.size(); depois++) {
            Regra regra = lista.get(ordem.get(depois));
            for (int antes = 0; antes < depois; antes++) {
                Regra anterior = lista.get(ordem.get(antes));
                if (casaComTudo(anterior) && maisAmpla(anterior.quando(), regra.quando())) {
                    problema("regras[" + ordem.get(depois) + "]", REGRA_ENCOBERTA,
                            "Esta regra nunca será usada: \"" + anterior.id() + "\" é testada antes e aceita qualquer texto");
                    break;
                }
            }
        }
    }

    private static boolean casaComTudo(Regra regra) {
        return regra.padrao().stream()
                .allMatch(e -> e instanceof Elemento.Variavel variavel && variavel.formato() == Formato.TEXTO);
    }

    private static boolean maisAmpla(Regra.Condicoes ampla, Regra.Condicoes restrita) {
        boolean processos = ampla.processos().isEmpty()
                || !restrita.processos().isEmpty() && ampla.processos().containsAll(restrita.processos());
        return processos
                && (ampla.cabecalhoInterno() == null || ampla.cabecalhoInterno().equals(restrita.cabecalhoInterno()))
                && (ampla.agrupamento() == null || ampla.agrupamento().equals(restrita.agrupamento()));
    }

    /** Variáveis dos trechos de {@code continuacao}, que viram campos do evento agrupado. */
    private Set<String> variaveisDoAgrupamento(Regra regra) {
        Set<String> variaveis = new HashSet<>();
        if (regra.quando().agrupamento() != null) {
            for (Trecho trecho : agrupamentos.get(regra.quando().agrupamento()).continuacao()) {
                percorrer("", trecho.padrao(), (local, nome) -> variaveis.add(nome));
            }
        }
        return variaveis;
    }

    /** Nomes usados no padrão, apontando os repetidos. */
    private Set<String> variaveis(String caminho, List<Elemento> padrao) {
        Set<String> nomes = new HashSet<>();
        percorrer(caminho, padrao, (local, nome) -> {
            if (!nomes.add(nome)) {
                problema(local + ".nome", VARIAVEL_REPETIDA, "A variável \"" + nome + "\" já foi usada neste padrão");
            }
        });
        return nomes;
    }

    private static void percorrer(String caminho, List<Elemento> elementos, VisitanteVariavel visitante) {
        for (int i = 0; i < elementos.size(); i++) {
            String local = caminho + "[" + i + "]";
            switch (elementos.get(i)) {
                case Elemento.Variavel variavel -> visitante.visitar(local, variavel.nome());
                case Elemento.UmDe umDe -> {
                    if (umDe.nome() != null) {
                        visitante.visitar(local, umDe.nome());
                    }
                }
                case Elemento.Opcional opcional -> percorrer(local + ".itens", opcional.itens(), visitante);
                case Elemento.Fixo fixo -> { }
                case Elemento.Espaco espaco -> { }
            }
        }
    }

    /** Texto dentro de {@code opcional} ou só com espaços não conta: o padrão casaria com quase tudo. */
    private void exigirAncora(String caminho, Casar casar, List<Elemento> padrao) {
        boolean temAncora = padrao.stream().anyMatch(elemento -> switch (elemento) {
            case Elemento.Fixo fixo -> !fixo.texto().isBlank();
            case Elemento.UmDe umDe -> umDe.valores().stream().noneMatch(String::isBlank);
            default -> false;
        });
        if (casar == Casar.CONTEM && !temAncora) {
            problema(caminho, PADRAO_SEM_ANCORA,
                    "Com \"contem\", o padrão precisa de um texto fixo ou de \"um de\" fora dos trechos opcionais");
        }
    }

    private void exigirVariavel(String caminho, String nome, Set<String> variaveis) {
        if (!variaveis.contains(nome)) {
            problema(caminho, REFERENCIA_INEXISTENTE, "Não existe a variável \"" + nome + "\" no padrão");
        }
    }

    private void problema(String caminho, Problema.Codigo codigo, String mensagem) {
        problemas.add(new Problema(caminho, codigo, mensagem));
    }

    @FunctionalInterface
    private interface VisitanteVariavel {
        void visitar(String caminho, String nome);
    }
}
