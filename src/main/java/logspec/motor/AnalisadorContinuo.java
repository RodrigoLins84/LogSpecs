package logspec.motor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import logspec.motor.agrupamento.Agrupador;
import logspec.motor.leitura.LeitorContinuo;
import logspec.motor.leitura.LinhaDatada;
import logspec.motor.leitura.Registro;
import logspec.motor.regra.Evento;

/**
 * Entrada do motor para um log que chega aos poucos. Não calcula heartbeats nem rajadas.
 *
 * <p>Só saem os eventos que não podem mais mudar. Para continuar mais tarde, comece outro analisador da primeira linha
 * que não saiu, com todas as linhas seguintes. As que já saíram vêm marcadas como processadas: elas não entram em
 * nenhum evento, mas o horário delas pode fechar um grupo. Sem elas, o resultado dependeria de onde o log foi cortado.
 */
public final class AnalisadorContinuo {

    private final LeitorContinuo leitor;
    private final Agrupador agrupador;
    /** Linhas em branco, pelo número da linha do registro a que se seguem. */
    private final Map<Long, List<Long>> emBranco = new HashMap<>();

    public AnalisadorContinuo(ConjuntoRegrasCompilado regras, SaidaContinua saida) {
        agrupador = new Agrupador(regras, evento -> saida.evento(evento, linhas(evento)));
        leitor = new LeitorContinuo(new LeitorContinuo.Saida() {
            @Override
            public void registro(Registro registro) {
                agrupador.receber(registro);
            }

            @Override
            public void relogio(String host, LocalDateTime horario) {
                agrupador.passarTempo(host, horario);
            }

            @Override
            public void emBranco(long numero, long registro) {
                emBranco.computeIfAbsent(registro, r -> new ArrayList<>()).add(numero);
            }

            @Override
            public void semRegistro(long numero) {
                saida.semRegistro(numero);
            }
        });
    }

    public void receber(LinhaDatada linha) {
        leitor.receber(linha);
    }

    /** Fecha tudo o que está aberto. Só chame quando nada mais puder se juntar às linhas recebidas. */
    public void concluir() {
        leitor.concluir();
        agrupador.concluir();
    }

    private List<Long> linhas(Evento evento) {
        if (emBranco.isEmpty()) {
            return evento.linhas();
        }
        Stream<Long> brancas = Stream.concat(Stream.of(evento.registro()), evento.juntados().stream())
                .map(r -> emBranco.remove(r.linha())).filter(Objects::nonNull).flatMap(List::stream);
        return Stream.concat(evento.linhas().stream(), brancas).sorted().toList();
    }
}
