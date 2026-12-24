package logspec.relatorio;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import logspec.motor.modelo.Severidade;

/**
 * Formato do JSON de {@link RelatorioJson}, para o OpenAPI: é dele que sai o cliente TypeScript.
 *
 * @param periodo ausente se nenhuma linha tiver horário
 * @param cortados o que ficou de fora de cada lista; ausente se nada foi cortado
 */
public record RelatorioCompacto(
        Totais totais,
        Periodo periodo,
        Map<String, Long> porRegra,
        Map<Severidade, Long> porSeveridade,
        Map<String, Map<String, Map<String, Long>>> distribuicoes,
        List<Grupo> grupos,
        List<FalhaDeHeartbeat> falhasHeartbeat,
        List<Rajada> rajadas,
        List<NaoReconhecido> naoReconhecidos,
        Map<String, Long> cortados) {

    public record Totais(long linhas, long eventos, long reconhecidos, long naoReconhecidos, long linhasSemCabecalho) {
    }

    public record Periodo(LocalDateTime de, LocalDateTime ate) {
    }

    public record Grupo(String agrupamento, String regra, Severidade severidade, LocalDateTime de,
            int quantidadeLinhas, Integer arquivo, List<Long> linhas, Map<String, String> campos, String fechamento) {
    }

    public record FalhaDeHeartbeat(String heartbeat, String tipo, Map<String, String> chave, LocalDateTime de,
            LocalDateTime ate, long segundos, long ocorrenciasPerdidas, boolean logSemLinhas) {
    }

    public record Rajada(String rajada, String host, String regra, Map<String, String> campos, long quantidade,
            LocalDateTime de, LocalDateTime ate) {
    }

    public record NaoReconhecido(Integer arquivo, long linha, String processo, Severidade severidade, int repeticoes,
            String mensagem) {
    }
}
