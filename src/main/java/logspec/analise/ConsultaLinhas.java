package logspec.analise;

import jakarta.enterprise.context.ApplicationScoped;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.NoSuchFileException;
import java.util.ArrayList;
import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.UUID;
import logspec.erros.ErroApi;
import logspec.motor.leitura.LeitorLinhas;

/**
 * Linhas de uma análise como estão nos arquivos enviados, para testar regras. O banco guarda o texto sem o cabeçalho
 * do syslog e sem as cores.
 */
@ApplicationScoped
public class ConsultaLinhas {

    /** O teste de regras aceita até este número de linhas. */
    static final int MAXIMO_DE_LINHAS = 500;
    private static final int MAXIMO_DE_CARACTERES = 1_000_000;

    private final ConsultaEventos eventos;
    private final ArmazemArquivos armazem;

    ConsultaLinhas(ConsultaEventos eventos, ArmazemArquivos armazem) {
        this.eventos = eventos;
        this.armazem = armazem;
    }

    /**
     * @param linhas na ordem do log
     * @param eventos quantos eventos couberam
     * @param total de eventos com o filtro
     */
    public record LinhasOriginais(List<String> linhas, int eventos, long total) {
    }

    /** @param caminhos dos arquivos da análise, na ordem dela */
    LinhasOriginais buscar(UUID analise, List<String> caminhos, ConsultaEventos.Filtro filtro) {
        SortedMap<Integer, List<Long>> porArquivo = new TreeMap<>();
        int linhas = 0;
        long caracteres = 0;
        int incluidos = 0;
        for (ConsultaEventos.Lugar lugar : eventos.lugares(analise, filtro, MAXIMO_DE_LINHAS)) {
            // Um evento sozinho que já passe do limite entra cortado: é melhor que não trazer nada.
            List<Long> numeros = lugar.linhas().subList(0, Math.min(lugar.linhas().size(), MAXIMO_DE_LINHAS));
            linhas += numeros.size();
            caracteres += lugar.caracteres();
            if (incluidos > 0 && (linhas > MAXIMO_DE_LINHAS || caracteres > MAXIMO_DE_CARACTERES)) {
                break;
            }
            porArquivo.computeIfAbsent(lugar.arquivo(), a -> new ArrayList<>()).addAll(numeros);
            incluidos++;
        }
        List<String> textos = new ArrayList<>();
        porArquivo.forEach((arquivo, numeros) -> {
            String caminho = caminhos.get(arquivo);
            try {
                textos.addAll(LeitorLinhas.originais(() -> armazem.abrir(caminho), numeros).values());
            } catch (NoSuchFileException e) {
                throw ErroApi.naoEncontrado("O arquivo enviado não está mais no disco");
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
        return new LinhasOriginais(textos, incluidos, eventos.pagina(analise, filtro, 0, 1).total());
    }
}
