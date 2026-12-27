package logspec.assistente;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import logspec.analise.Analises;
import logspec.analise.ConsultaEventos;
import logspec.analise.ConsultaEventos.EventoParaRegra;
import logspec.analise.ConsultaEventos.EventoResumido;
import logspec.analise.ConsultaLinhas;
import logspec.erros.ErroApi;
import logspec.motor.modelo.ConjuntoRegras;
import logspec.regras.ConjuntosDeRegras;
import logspec.regras.LeitorRegras;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/** Confere o pedido de sugestão e junta o que ele precisa, antes de incomodar o modelo. */
@ApplicationScoped
public class PreparadorDeSugestao {

    static final int MAXIMO_DE_EVENTOS = BlocoDeMensagens.MAXIMO_DE_LINHAS;
    /** O modelo só recebe a primeira linha do grupo, então cabem mais. */
    static final int MAXIMO_NO_GRUPO = 100;

    private final Analises analises;
    private final ConsultaEventos eventos;
    private final ConsultaLinhas linhas;
    private final ConjuntosDeRegras conjuntos;
    private final Configuracoes configuracoes;
    private final LeitorRegras leitor = new LeitorRegras();

    PreparadorDeSugestao(Analises analises, ConsultaEventos eventos, ConsultaLinhas linhas,
            ConjuntosDeRegras conjuntos, Configuracoes configuracoes) {
        this.analises = analises;
        this.eventos = eventos;
        this.linhas = linhas;
        this.conjuntos = conjuntos;
        this.configuracoes = configuracoes;
    }

    /**
     * @param eventos sem {@code primeira}, até 40 mensagens do mesmo tipo: a regra precisa casar com todas. Com ela, de 2
     *         a 100 linhas de um mesmo grupo
     * @param primeira a que abre o grupo: a regra é feita só para ela
     */
    public record PedidoDeSugestaoDeRegra(@Schema(required = true) UUID analiseId,
            @Schema(required = true, minItems = 1, maxItems = MAXIMO_NO_GRUPO) List<Long> eventos, Long primeira) {
    }

    PedidoDeRegra preparar(PedidoDeSugestaoDeRegra pedido) {
        if (pedido == null || pedido.analiseId() == null || pedido.eventos() == null
                || pedido.eventos().stream().anyMatch(e -> e == null)) {
            throw ErroApi.pedidoInvalido("Informe \"analiseId\" e \"eventos\"");
        }
        Set<Long> ids = new TreeSet<>(pedido.eventos());
        boolean grupo = pedido.primeira() != null;
        if (grupo && (ids.size() < 2 || ids.size() > MAXIMO_NO_GRUPO)) {
            throw ErroApi.pedidoInvalido("Escolha de 2 a " + MAXIMO_NO_GRUPO + " linhas para formar um grupo");
        }
        if (!grupo && (ids.isEmpty() || ids.size() > MAXIMO_DE_EVENTOS)) {
            throw ErroApi.pedidoInvalido("Escolha de 1 a " + MAXIMO_DE_EVENTOS + " eventos para sugerir uma regra");
        }
        Configuracoes.Configuracao configuracao = configuracoes.ler();
        if (configuracao.modelo() == null) {
            throw ErroApi.conflito("Escolha um modelo em Configurações");
        }
        record Dados(UUID conjunto, List<String> caminhos, LocalDate dataReferencia) {
        }
        Dados dados = QuarkusTransaction.requiringNew().call(() -> {
            var analise = analises.exigirConcluida(pedido.analiseId());
            return new Dados(analise.versao.conjunto.id, analise.arquivos.stream().map(a -> a.caminho).toList(),
                    analise.dataReferencia);
        });
        List<EventoResumido> escolhidos = eventos.resumidos(pedido.analiseId(), ids);
        if (escolhidos.size() < ids.size()) {
            throw ErroApi.naoEncontrado("Evento não encontrado nesta análise");
        }
        if (grupo) {
            conferirOrigem(escolhidos, pedido.primeira());
        }
        // A mais nova, e não a da análise: é nela que a regra vai ser salva.
        ObjectNode regras = (ObjectNode) conjuntos.versao(dados.conjunto(),
                conjuntos.versoes(dados.conjunto()).getFirst().numero()).regras();
        ConjuntoRegras conjunto = leitor.ler(regras.toString());
        List<String> originais = linhas.dosEventos(pedido.analiseId(), dados.caminhos(), ids);
        if (grupo) {
            MontadorDeGrupo.Grupo novo =
                    MontadorDeGrupo.montar(regras, escolhidos, originais, dados.dataReferencia());
            String id = novo.agrupamento().get("id").asText();
            EventoResumido primeira = escolhidos.getFirst();
            return new PedidoDeRegra(pedido.analiseId(), dados.conjunto(), configuracao.endereco(),
                    configuracao.modelo(), MontadorDeGrupo.com(regras, novo.agrupamento()),
                    List.of(new EventoParaRegra(primeira.id(), primeira.processo(), primeira.cabecalhoInterno(), id,
                            primeira.regra(), primeira.mensagem())),
                    ids, Condicoes.doGrupo(id), originais, novo.agrupamento(), novo.erros());
        }
        return new PedidoDeRegra(pedido.analiseId(), dados.conjunto(), configuracao.endereco(), configuracao.modelo(),
                regras, escolhidos.stream().map(PreparadorDeSugestao::paraRegra).toList(), ids,
                Condicoes.dosEventos(escolhidos, conjunto), originais, null, List.of());
    }

    /** O motor só junta linhas da mesma origem, e a primeira é a que abre. */
    private static void conferirOrigem(List<EventoResumido> eventos, long primeira) {
        EventoResumido abre = eventos.getFirst();
        if (abre.id() != primeira) {
            throw ErroApi.pedidoInvalido("A primeira linha do grupo precisa vir antes das outras no log");
        }
        if (!eventos.stream().allMatch(e -> e.host().equals(abre.host()) && e.processo().equals(abre.processo())
                && Objects.equals(e.pid(), abre.pid()))) {
            throw ErroApi.pedidoInvalido("As linhas de um grupo precisam ter o mesmo host, processo e PID");
        }
    }

    private static EventoParaRegra paraRegra(EventoResumido e) {
        return new EventoParaRegra(e.id(), e.processo(), e.cabecalhoInterno(), e.agrupamento(), e.regra(),
                e.mensagem());
    }
}
