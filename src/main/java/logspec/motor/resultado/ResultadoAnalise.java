package logspec.motor.resultado;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import logspec.motor.agrupamento.Fechamento;
import logspec.motor.heartbeat.FalhaHeartbeat;
import logspec.motor.modelo.Severidade;
import logspec.motor.rajada.RajadaEncontrada;

/**
 * Resumo de uma análise. As listas têm no máximo {@link #MAXIMO_POR_LISTA} itens; os totais são sempre exatos.
 *
 * @param periodo nulo se nenhuma linha tiver horário
 * @param porRegra eventos por id de regra, só das que ocorreram
 * @param distribuicoes regra, campo, valor e quantidade, do valor mais comum para o menos comum
 * @param cortados o que ficou de fora de cada lista; em {@code distribuicoes.<regra>}, são ocorrências
 * @param listados frases das regras {@code listar} e de todos os eventos {@code CRITICO}; só para a versão em texto
 */
public record ResultadoAnalise(
        Totais totais,
        Periodo periodo,
        Map<String, Long> porRegra,
        Map<Severidade, Long> porSeveridade,
        Map<String, Map<String, Map<String, Long>>> distribuicoes,
        List<Grupo> grupos,
        List<FalhaHeartbeat> falhasHeartbeat,
        List<RajadaEncontrada> rajadas,
        List<NaoReconhecido> naoReconhecidos,
        Map<String, Long> cortados,
        List<Listado> listados) {

    public static final int MAXIMO_POR_LISTA = 1000;

    /** @param linhas sem contar as em branco */
    public record Totais(long linhas, long eventos, long reconhecidos, long naoReconhecidos, long linhasSemCabecalho) {
    }

    public record Periodo(LocalDateTime de, LocalDateTime ate) {
    }

    /**
     * @param arquivo posição, a partir de 0, do arquivo da primeira linha; nulo se a análise tiver um arquivo só
     * @param regra nula se nenhuma regra casou com o grupo
     * @param fechamento nulo nos grupos de continuação
     */
    public record Grupo(
            String agrupamento,
            String regra,
            Severidade severidade,
            LocalDateTime de,
            int quantidadeLinhas,
            Integer arquivo,
            List<Long> linhas,
            Map<String, String> campos,
            Fechamento fechamento) {
    }

    /** @param arquivo nulo se a análise tiver um arquivo só */
    public record NaoReconhecido(
            Integer arquivo, long linha, String processo, Severidade severidade, int repeticoes, String mensagem) {
    }

    /**
     * Eventos com a mesma frase.
     *
     * @param regra nula em um evento {@code CRITICO} não reconhecido
     */
    public record Listado(
            String regra, Severidade severidade, String frase, long quantidade, LocalDateTime primeiro) {
    }
}
