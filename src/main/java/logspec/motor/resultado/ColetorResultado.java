package logspec.motor.resultado;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import logspec.motor.heartbeat.FalhaHeartbeat;
import logspec.motor.heartbeat.HorariosDoLog;
import logspec.motor.leitura.ResumoLeitura;
import logspec.motor.modelo.Regra;
import logspec.motor.modelo.Regra.Relatorio.Acao;
import logspec.motor.modelo.Severidade;
import logspec.motor.rajada.RajadaEncontrada;
import logspec.motor.regra.Evento;
import logspec.motor.resultado.ResultadoAnalise.Grupo;
import logspec.motor.resultado.ResultadoAnalise.Listado;
import logspec.motor.resultado.ResultadoAnalise.NaoReconhecido;
import logspec.motor.resultado.ResultadoAnalise.Periodo;
import logspec.motor.resultado.ResultadoAnalise.Totais;

/** Acumula o resultado durante a análise, com memória limitada. Serve para uma só análise. */
public final class ColetorResultado {

    /** Aceita a chave nula, dos eventos sem regra. */
    private final Map<String, Regra> regras = new HashMap<>();
    private final boolean variosArquivos;
    private long eventos;
    private long naoReconhecidos;
    private final Map<String, Long> porRegra = new TreeMap<>();
    private final Map<Severidade, Long> porSeveridade = new LinkedHashMap<>();
    private final Map<String, Map<String, Long>> valores = new TreeMap<>();
    private final List<Grupo> grupos = new ArrayList<>();
    private final List<NaoReconhecido> listaNaoReconhecidos = new ArrayList<>();
    private final Map<ChaveListado, Contagem> listados = new LinkedHashMap<>();
    private final Map<String, Long> cortados = new TreeMap<>();

    public ColetorResultado(List<Regra> regras, boolean variosArquivos) {
        regras.forEach(r -> this.regras.put(r.id(), r));
        this.variosArquivos = variosArquivos;
        List.of(Severidade.values()).reversed().forEach(s -> porSeveridade.put(s, 0L));
    }

    public void receber(Evento evento) {
        eventos++;
        porSeveridade.merge(evento.severidade(), 1L, Long::sum);
        Regra regra = regras.get(evento.regra());
        if (regra == null) {
            naoReconhecidos++;
            acrescentar("naoReconhecidos", listaNaoReconhecidos, new NaoReconhecido(arquivo(evento),
                    evento.registro().linha(), evento.registro().processo(), evento.severidade(),
                    evento.registro().repeticoes(), evento.mensagem()));
        } else {
            porRegra.merge(regra.id(), 1L, Long::sum);
            if (regra.relatorio().acao() == Acao.DISTRIBUICAO) {
                distribuir(regra, evento);
            }
        }
        if (evento.agrupamento() != null) {
            List<Long> linhas = evento.linhas();
            acrescentar("grupos", grupos, new Grupo(evento.agrupamento(), evento.regra(), evento.severidade(),
                    evento.registro().horario(), linhas.size(), arquivo(evento), linhas, evento.campos(),
                    evento.fechamento()));
        }
        listar(regra, evento);
    }

    public ResultadoAnalise concluir(ResumoLeitura leitura, HorariosDoLog horarios, List<FalhaHeartbeat> falhas,
            List<RajadaEncontrada> rajadas) {
        List<FalhaHeartbeat> primeirasFalhas = cortar("falhasHeartbeat", falhas);
        List<RajadaEncontrada> primeirasRajadas = cortar("rajadas", rajadas);
        return new ResultadoAnalise(
                new Totais(leitura.linhas(), eventos, eventos - naoReconhecidos, naoReconhecidos,
                        leitura.linhasSemCabecalho()),
                horarios.vazio() ? null : new Periodo(horarios.inicio(), horarios.fim()),
                Collections.unmodifiableMap(porRegra),
                Collections.unmodifiableMap(porSeveridade),
                distribuicoes(),
                List.copyOf(grupos),
                primeirasFalhas,
                primeirasRajadas,
                List.copyOf(listaNaoReconhecidos),
                Collections.unmodifiableMap(cortados),
                listados.entrySet().stream()
                        .map(e -> new Listado(e.getKey().regra(), e.getKey().severidade(), e.getKey().frase(),
                                e.getValue().quantidade, e.getValue().primeiro))
                        .toList());
    }

    private Integer arquivo(Evento evento) {
        return variosArquivos ? evento.registro().arquivo() : null;
    }

    private void distribuir(Regra regra, Evento evento) {
        String valor = evento.campos().get(regra.relatorio().campo());
        if (valor == null) {
            return;
        }
        Map<String, Long> contagens = valores.computeIfAbsent(regra.id(), r -> new HashMap<>());
        if (contagens.containsKey(valor) || contagens.size() < ResultadoAnalise.MAXIMO_POR_LISTA) {
            contagens.merge(valor, 1L, Long::sum);
        } else {
            cortados.merge("distribuicoes." + regra.id(), 1L, Long::sum);
        }
    }

    private Map<String, Map<String, Map<String, Long>>> distribuicoes() {
        Map<String, Map<String, Map<String, Long>>> prontas = new LinkedHashMap<>();
        valores.forEach((regra, contagens) -> {
            Map<String, Long> ordenadas = new LinkedHashMap<>();
            contagens.entrySet().stream()
                    .sorted(Map.Entry.<String, Long>comparingByValue().reversed().thenComparing(Map.Entry::getKey))
                    .forEach(e -> ordenadas.put(e.getKey(), e.getValue()));
            prontas.put(regra, Map.of(regras.get(regra).relatorio().campo(),
                    Collections.unmodifiableMap(ordenadas)));
        });
        return Collections.unmodifiableMap(prontas);
    }

    private void listar(Regra regra, Evento evento) {
        Acao acao = regra == null ? null : regra.relatorio().acao();
        boolean critico = evento.severidade() == Severidade.CRITICO && acao != Acao.IGNORAR;
        if (acao != Acao.LISTAR && !critico) {
            return;
        }
        String modelo = regra == null ? null : regra.relatorio().frase();
        String frase = modelo == null ? evento.mensagem() : Frase.montar(modelo, evento.campos());
        ChaveListado chave = new ChaveListado(evento.regra(), evento.severidade(), frase);
        Contagem contagem = listados.get(chave);
        if (contagem == null) {
            if (listados.size() >= ResultadoAnalise.MAXIMO_POR_LISTA) {
                cortados.merge("listados", 1L, Long::sum);
                return;
            }
            contagem = new Contagem(evento.registro().horario());
            listados.put(chave, contagem);
        }
        contagem.quantidade++;
    }

    private <T> void acrescentar(String nome, List<T> lista, T item) {
        if (lista.size() < ResultadoAnalise.MAXIMO_POR_LISTA) {
            lista.add(item);
        } else {
            cortados.merge(nome, 1L, Long::sum);
        }
    }

    private <T> List<T> cortar(String nome, List<T> lista) {
        if (lista.size() <= ResultadoAnalise.MAXIMO_POR_LISTA) {
            return List.copyOf(lista);
        }
        cortados.put(nome, (long) lista.size() - ResultadoAnalise.MAXIMO_POR_LISTA);
        return List.copyOf(lista.subList(0, ResultadoAnalise.MAXIMO_POR_LISTA));
    }

    private record ChaveListado(String regra, Severidade severidade, String frase) {
    }

    private static final class Contagem {
        private final LocalDateTime primeiro;
        private long quantidade;

        Contagem(LocalDateTime primeiro) {
            this.primeiro = primeiro;
        }
    }
}
