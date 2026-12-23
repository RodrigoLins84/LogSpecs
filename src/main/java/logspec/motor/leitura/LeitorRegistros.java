package logspec.motor.leitura;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Transforma as linhas dos arquivos em registros, em ordem e um por vez. */
public final class LeitorRegistros {

    private static final Pattern REPETIDA = Pattern.compile(
            "message repeated ([1-9]\\d{0,8}) times: \\[ ?(.*)\\]\\s*", Pattern.DOTALL);

    private final InferenciaAno anos;
    private final Consumer<Registro> saida;
    private Registro pendente;
    private final List<Linha> continuacoes = new ArrayList<>();
    private long linhas;
    private long semCabecalho;

    private LeitorRegistros(InferenciaAno anos, Consumer<Registro> saida) {
        this.anos = anos;
        this.saida = saida;
    }

    /** Lê cada fonte duas vezes: a primeira só para descobrir os anos. */
    public static ResumoLeitura ler(List<FonteLinhas> fontes, LocalDate dataReferencia, Consumer<Registro> saida)
            throws IOException {
        InferenciaAno anos = new InferenciaAno();
        LeitorLinhas.ler(fontes, linha -> CabecalhoSyslog.ler(linha.texto()).ifPresent(cabecalho -> {
            if (cabecalho.momento() instanceof CabecalhoSyslog.SemAno semAno) {
                anos.observar(semAno.dia());
            }
        }));
        anos.concluir(dataReferencia);

        LeitorRegistros leitor = new LeitorRegistros(anos, saida);
        LeitorLinhas.ler(fontes, leitor::receber);
        leitor.liberar();
        return new ResumoLeitura(leitor.linhas, leitor.semCabecalho);
    }

    private void receber(Linha linha) {
        linhas++;
        Optional<Registro> registro = CabecalhoSyslog.ler(linha.texto()).flatMap(c -> registro(linha, c));
        if (registro.isPresent()) {
            liberar();
            pendente = registro.get();
        } else if (pendente != null) {
            continuacoes.add(linha);
        } else {
            semCabecalho++;
        }
    }

    private Optional<Registro> registro(Linha linha, CabecalhoSyslog cabecalho) {
        return horario(cabecalho.momento()).map(horario -> {
            Matcher repetida = REPETIDA.matcher(cabecalho.corpo());
            boolean repete = repetida.matches();
            return new Registro(linha.arquivo(), linha.numero(), horario,
                    cabecalho.host(), cabecalho.processo(), cabecalho.pid(),
                    repete ? repetida.group(2) : cabecalho.corpo(),
                    repete ? Integer.parseInt(repetida.group(1)) : 1,
                    List.of());
        });
    }

    private Optional<LocalDateTime> horario(CabecalhoSyslog.Momento momento) {
        return switch (momento) {
            case CabecalhoSyslog.Completo completo -> Optional.of(completo.horario());
            case CabecalhoSyslog.SemAno semAno -> anos.datar(semAno.dia()).map(data -> data.atTime(semAno.hora()));
        };
    }

    private void liberar() {
        if (pendente == null) {
            return;
        }
        saida.accept(continuacoes.isEmpty() ? pendente : comContinuacoes(pendente));
        pendente = null;
        continuacoes.clear();
    }

    private Registro comContinuacoes(Registro r) {
        return new Registro(r.arquivo(), r.linha(), r.horario(), r.host(), r.processo(), r.pid(),
                r.corpo(), r.repeticoes(), continuacoes);
    }
}
