package logspec.motor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import logspec.motor.leitura.DatadorDeLinhas;
import logspec.motor.leitura.LinhaDatada;
import logspec.motor.regra.Evento;

/** Log contínuo em memória, que faz com o {@link AnalisadorContinuo} o mesmo que o processador faz com o banco. */
final class LogEmPaginas {

    /** Evento definitivo e as linhas dele. */
    record Fechado(Evento evento, List<Long> linhas) {
    }

    private final ConjuntoRegrasCompilado regras;
    private final DatadorDeLinhas datador;
    private final List<String> textos = new ArrayList<>();
    private final List<LocalDateTime> horarios = new ArrayList<>();
    /** Quantas vezes cada linha saiu. Mais de uma é erro. */
    final Map<Long, Integer> saidas = new TreeMap<>();
    final List<Fechado> fechados = new ArrayList<>();
    final List<Long> semRegistro = new ArrayList<>();

    LogEmPaginas(ConjuntoRegrasCompilado regras, LocalDateTime inicio) {
        this.regras = regras;
        this.datador = new DatadorDeLinhas(inicio);
    }

    void receber(List<String> pagina) {
        for (String linha : pagina) {
            textos.add(linha);
            horarios.add(datador.datar(linha));
        }
    }

    void processar(boolean concluir) {
        int primeira = 0;
        while (primeira < textos.size() && saidas.containsKey(primeira + 1L)) {
            primeira++;
        }
        List<LinhaDatada> linhas = new ArrayList<>();
        for (int i = primeira; i < textos.size(); i++) {
            linhas.add(new LinhaDatada(i + 1L, horarios.get(i), textos.get(i), saidas.containsKey(i + 1L)));
        }
        AnalisadorContinuo analisador = new AnalisadorContinuo(regras, new SaidaContinua() {
            @Override
            public void evento(Evento evento, List<Long> numeros) {
                fechados.add(new Fechado(evento, numeros));
                numeros.forEach(n -> saidas.merge(n, 1, Integer::sum));
            }

            @Override
            public void semRegistro(long numero) {
                semRegistro.add(numero);
                saidas.merge(numero, 1, Integer::sum);
            }
        });
        linhas.forEach(analisador::receber);
        if (concluir) {
            analisador.concluir();
        }
    }
}
