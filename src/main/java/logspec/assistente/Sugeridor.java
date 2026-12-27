package logspec.assistente;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.IntConsumer;
import java.util.UUID;
import logspec.analise.ConsultaEventos;
import logspec.analise.ConsultaEventos.EventoParaRegra;
import logspec.erros.ErroApi;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/** Pede uma regra ao modelo e confere a resposta. O que não serve volta a ele com o erro exato. Não grava nada. */
@ApplicationScoped
public class Sugeridor {

    static final int MAXIMO_DE_TENTATIVAS = 3;
    private static final int MAXIMO_DE_TOKENS = 2_000;

    private final ConsultaEventos eventos;

    Sugeridor(ConsultaEventos eventos) {
        this.eventos = eventos;
    }

    /**
     * @param conjuntoId o conjunto em que a regra foi testada, na versão mais nova
     * @param regra no formato de {@code contracts/regras.schema.json}
     * @param agrupamento a criar junto com a regra; falta se as linhas não forem de um grupo novo
     * @param explicacao texto do modelo: pode ter erros e é só texto
     * @param valida casa com todas as mensagens escolhidas e não tem erros
     * @param erros o que falta corrigir; vazio se for válida
     * @param linhas originais das mensagens escolhidas, para testar
     * @param outrasNaoReconhecidas outros eventos da análise que a regra pega e que nenhuma regra reconheceu
     * @param outrasReconhecidas outros eventos da análise que a regra pega, mas que outra regra já reconheceu
     */
    public record RegraSugerida(
            UUID conjuntoId,
            @Schema(implementation = Object.class) JsonNode regra,
            @Schema(implementation = Object.class) JsonNode agrupamento,
            String explicacao,
            String modelo,
            boolean valida,
            List<String> erros,
            List<String> avisos,
            List<String> linhas,
            long outrasNaoReconhecidas,
            long outrasReconhecidas) {
    }

    /** Faz um pedido ao modelo e espera a resposta. */
    @FunctionalInterface
    interface Modelo {
        ClienteLmStudio.Resposta conversar(List<ClienteLmStudio.Mensagem> conversa, int maximoDeTokens);
    }

    private record Candidata(ConversorDeSugestao.Convertida convertida, AvaliadorDeSugestao.Avaliacao avaliacao) {

        /** Uma regra inválida nem foi testada. */
        int nota() {
            return avaliacao.serve() ? Integer.MAX_VALUE
                    : avaliacao.regra() == null ? Integer.MIN_VALUE : -avaliacao.naoCasaram().size();
        }
    }

    /**
     * @param aoTentar avisado do número de cada tentativa, a partir de 1
     * @return a primeira que servir ou, se nenhuma servir, a melhor, com os erros
     */
    RegraSugerida sugerir(PedidoDeRegra pedido, Modelo modelo, IntConsumer aoTentar) {
        BlocoDeMensagens bloco = BlocoDeMensagens.deMensagens(
                pedido.mensagens().stream().map(EventoParaRegra::mensagem).distinct().toList());
        List<ClienteLmStudio.Mensagem> inicio = ConversaDeSugestao.inicio(bloco);
        AvaliadorDeSugestao avaliador = new AvaliadorDeSugestao(pedido.conjunto(), pedido.mensagens());
        Set<String> ids = pedido.idsDeRegras();
        List<ClienteLmStudio.Mensagem> conversa = inicio;
        Candidata melhor = null;
        for (int tentativa = 1; tentativa <= MAXIMO_DE_TENTATIVAS; tentativa++) {
            aoTentar.accept(tentativa);
            ClienteLmStudio.Resposta resposta;
            try {
                resposta = modelo.conversar(conversa, MAXIMO_DE_TOKENS);
            } catch (ErroApi e) {
                if (melhor == null) {
                    throw e;
                }
                // Uma sugestão com erros ainda ajuda mais que só a mensagem da queda.
                return resultado(pedido, melhor, bloco,
                        List.of("A tentativa " + tentativa + " de corrigir falhou. " + e.getMessage()));
            }
            Optional<ConversorDeSugestao.Convertida> convertida =
                    ConversorDeSugestao.converter(resposta.texto(), pedido.quando(), ids::contains);
            if (convertida.isEmpty()) {
                conversa = ConversaDeSugestao.comErros(inicio, resposta.texto(), List.of(resposta.cortada()
                        ? "O JSON ficou incompleto por ser longo demais. Use menos partes"
                        : "A resposta não é o JSON pedido"), List.of());
                continue;
            }
            Candidata nova = new Candidata(convertida.get(), avaliador.avaliar(convertida.get()));
            if (nova.avaliacao().serve()) {
                return resultado(pedido, nova, bloco, List.of());
            }
            if (melhor == null || nova.nota() >= melhor.nota()) {
                melhor = nova;
            }
            conversa = ConversaDeSugestao.comErros(inicio, resposta.texto(), nova.avaliacao().erros(),
                    nova.avaliacao().naoCasaram());
        }
        if (melhor == null) {
            throw ErroApi.falhaNoAssistente("O modelo não devolveu uma regra em " + MAXIMO_DE_TENTATIVAS
                    + " tentativas. Tente com menos mensagens ou escolha outro modelo em Configurações.");
        }
        return resultado(pedido, melhor, bloco, List.of());
    }

    private RegraSugerida resultado(PedidoDeRegra pedido, Candidata escolhida, BlocoDeMensagens bloco,
            List<String> avisosDaBusca) {
        AvaliadorDeSugestao.Avaliacao avaliacao = escolhida.avaliacao();
        List<String> erros = new ArrayList<>(pedido.errosDoGrupo());
        erros.addAll(avaliacao.erros());
        List<String> avisos = new ArrayList<>(avisosDaBusca);
        avisos.addAll(avaliacao.avisos());
        if (bloco.linhasFora() > 0 || bloco.linhasReduzidas() > 0) {
            avisos.add("As mensagens escolhidas são longas, e o modelo não recebeu todo o texto delas. O teste usou tudo");
        }
        ContagemDeCapturas contagem = avaliacao.regra() == null ? ContagemDeCapturas.NENHUMA
                : ContagemDeCapturas.contar(eventos, pedido.analise(), avaliacao.regra(),
                        pedido.mensagens().stream().map(EventoParaRegra::processo).distinct().toList(),
                        pedido.escolhidos(), pedido.comoNoGrupo());
        return new RegraSugerida(pedido.conjuntoId(), escolhida.convertida().regra(), pedido.agrupamento(),
                escolhida.convertida().explicacao(), pedido.modelo(), erros.isEmpty(), erros, avisos, pedido.linhas(),
                contagem.naoReconhecidos(), contagem.reconhecidos());
    }
}
