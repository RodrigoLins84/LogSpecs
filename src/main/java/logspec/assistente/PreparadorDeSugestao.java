package logspec.assistente;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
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

    /** @param eventos mensagens do mesmo tipo: a regra precisa casar com todas */
    public record PedidoDeSugestaoDeRegra(@Schema(required = true) UUID analiseId,
            @Schema(required = true, minItems = 1, maxItems = MAXIMO_DE_EVENTOS) List<Long> eventos) {
    }

    PedidoDeRegra preparar(PedidoDeSugestaoDeRegra pedido) {
        if (pedido == null || pedido.analiseId() == null || pedido.eventos() == null
                || pedido.eventos().stream().anyMatch(e -> e == null)) {
            throw ErroApi.pedidoInvalido("Informe \"analiseId\" e \"eventos\"");
        }
        Set<Long> ids = new TreeSet<>(pedido.eventos());
        if (ids.isEmpty() || ids.size() > MAXIMO_DE_EVENTOS) {
            throw ErroApi.pedidoInvalido("Escolha de 1 a " + MAXIMO_DE_EVENTOS + " eventos para sugerir uma regra");
        }
        Configuracoes.Configuracao configuracao = configuracoes.ler();
        if (configuracao.modelo() == null) {
            throw ErroApi.conflito("Escolha um modelo em Configurações");
        }
        record Dados(UUID conjunto, List<String> caminhos) {
        }
        Dados dados = QuarkusTransaction.requiringNew().call(() -> {
            var analise = analises.exigirConcluida(pedido.analiseId());
            return new Dados(analise.versao.conjunto.id, analise.arquivos.stream().map(a -> a.caminho).toList());
        });
        List<EventoResumido> escolhidos = eventos.resumidos(pedido.analiseId(), ids);
        if (escolhidos.size() < ids.size()) {
            throw ErroApi.naoEncontrado("Evento não encontrado nesta análise");
        }
        // A mais nova, e não a da análise: é nela que a regra vai ser salva.
        ObjectNode regras = (ObjectNode) conjuntos.versao(dados.conjunto(),
                conjuntos.versoes(dados.conjunto()).getFirst().numero()).regras();
        ConjuntoRegras conjunto = leitor.ler(regras.toString());
        List<String> originais = linhas.dosEventos(pedido.analiseId(), dados.caminhos(), ids);
        return new PedidoDeRegra(pedido.analiseId(), dados.conjunto(), configuracao.endereco(), configuracao.modelo(),
                regras, escolhidos.stream().map(PreparadorDeSugestao::paraRegra).toList(), ids,
                Condicoes.dosEventos(escolhidos, conjunto), originais, null, List.of());
    }

    private static EventoParaRegra paraRegra(EventoResumido e) {
        return new EventoParaRegra(e.id(), e.processo(), e.cabecalhoInterno(), e.agrupamento(), e.regra(),
                e.mensagem());
    }
}
