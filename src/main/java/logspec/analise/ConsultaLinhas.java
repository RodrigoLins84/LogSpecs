package logspec.analise;

import jakarta.enterprise.context.ApplicationScoped;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.NoSuchFileException;
import java.util.ArrayList;
import java.util.Collection;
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
        Cabem cabem = ler(caminhos, eventos.lugares(analise, filtro, MAXIMO_DE_LINHAS));
        return new LinhasOriginais(cabem.linhas(), cabem.eventos(), eventos.pagina(analise, filtro, 0, 1).total());
    }

    /** As linhas dos eventos pedidos, na ordem do log, com o mesmo limite. */
    public List<String> dosEventos(UUID analise, List<String> caminhos, Collection<Long> ids) {
        return ler(caminhos, eventos.lugares(analise, ids)).linhas();
    }

    private record Cabem(List<String> linhas, int eventos) {
    }

    /** Os primeiros eventos que cabem no teste de regras. */
    public static List<ConsultaEventos.Lugar> queCabem(List<ConsultaEventos.Lugar> lugares) {
        List<ConsultaEventos.Lugar> cabem = new ArrayList<>();
        int linhas = 0;
        long caracteres = 0;
        for (ConsultaEventos.Lugar lugar : lugares) {
            // Um evento sozinho que já passe do limite entra cortado: é melhor que não trazer nada.
            List<Long> numeros = lugar.linhas().subList(0, Math.min(lugar.linhas().size(), MAXIMO_DE_LINHAS));
            linhas += numeros.size();
            caracteres += lugar.caracteres();
            if (!cabem.isEmpty() && (linhas > MAXIMO_DE_LINHAS || caracteres > MAXIMO_DE_CARACTERES)) {
                break;
            }
            cabem.add(new ConsultaEventos.Lugar(lugar.arquivo(), numeros, lugar.caracteres()));
        }
        return cabem;
    }

    private Cabem ler(List<String> caminhos, List<ConsultaEventos.Lugar> lugares) {
        List<ConsultaEventos.Lugar> cabem = queCabem(lugares);
        SortedMap<Integer, List<Long>> porArquivo = new TreeMap<>();
        cabem.forEach(l -> porArquivo.computeIfAbsent(l.arquivo(), a -> new ArrayList<>()).addAll(l.linhas()));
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
        return new Cabem(textos, cabem.size());
    }
}
