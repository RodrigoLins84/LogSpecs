package logspec.assistente;

import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import logspec.analise.ConsultaEventos.EventoParaRegra;
import logspec.analise.ConsultaEventos.EventoResumido;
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

    private final FontesDeEventos fontes;
    private final ConjuntosDeRegras conjuntos;
    private final Configuracoes configuracoes;
    private final LeitorRegras leitor = new LeitorRegras();

    PreparadorDeSugestao(FontesDeEventos fontes, ConjuntosDeRegras conjuntos, Configuracoes configuracoes) {
        this.fontes = fontes;
        this.conjuntos = conjuntos;
        this.configuracoes = configuracoes;
    }

    /**
     * @param analiseId falta se os eventos forem de um log contínuo
     * @param logId falta se os eventos forem de uma análise
     * @param de início do período do log em que se contam os outros eventos que a regra pega; só com {@code logId}
     * @param ate fim do mesmo período, inclusive
     * @param eventos ids ou, em um log contínuo, o número da primeira linha de cada evento. Sem {@code primeira}, até 40 mensagens do mesmo tipo: a regra precisa casar com todas. Com ela, de 2
     *         a 100 linhas de um mesmo grupo
     * @param primeira a que abre o grupo: a regra é feita só para ela
     */
    public record PedidoDeSugestaoDeRegra(UUID analiseId, UUID logId, LocalDateTime de, LocalDateTime ate,
            @Schema(required = true, minItems = 1, maxItems = MAXIMO_NO_GRUPO) List<Long> eventos, Long primeira) {
    }

    PedidoDeRegra preparar(PedidoDeSugestaoDeRegra pedido) {
        if (pedido == null || pedido.eventos() == null || pedido.eventos().stream().anyMatch(e -> e == null)) {
            throw ErroApi.pedidoInvalido("Informe \"eventos\"");
        }
        Origem origem = Origem.conferida(pedido.analiseId(), pedido.logId(), pedido.de(), pedido.ate());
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
        FonteDeEventos fonte = fontes.abrir(origem);
        List<EventoResumido> escolhidos = fonte.resumidos(ids);
        if (escolhidos.size() < ids.size()) {
            throw ErroApi.naoEncontrado(fonte.naoEncontrado());
        }
        if (grupo) {
            conferirOrigem(escolhidos, pedido.primeira());
        }
        // A mais nova, e não a que gerou os eventos: é nela que a regra vai ser salva.
        UUID doConjunto = fonte.conjunto();
        ObjectNode regras = (ObjectNode) conjuntos.versao(doConjunto,
                conjuntos.versoes(doConjunto).getFirst().numero()).regras();
        ConjuntoRegras conjunto = leitor.ler(regras.toString());
        List<String> originais = fonte.originais(ids);
        if (grupo) {
            MontadorDeGrupo.Grupo novo =
                    MontadorDeGrupo.montar(regras, escolhidos, originais, fonte.dataReferencia(escolhidos));
            String id = novo.agrupamento().get("id").asText();
            EventoResumido primeira = escolhidos.getFirst();
            return new PedidoDeRegra(origem, fonte, configuracao.endereco(), configuracao.modelo(),
                    MontadorDeGrupo.com(regras, novo.agrupamento()),
                    List.of(new EventoParaRegra(primeira.id(), primeira.processo(), primeira.cabecalhoInterno(), id,
                            primeira.regra(), primeira.mensagem())),
                    ids, Condicoes.doGrupo(id), originais, novo.agrupamento(), novo.erros());
        }
        return new PedidoDeRegra(origem, fonte, configuracao.endereco(), configuracao.modelo(), regras,
                escolhidos.stream().map(PreparadorDeSugestao::paraRegra).toList(), ids,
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
