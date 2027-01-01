package logspec.motor.leitura;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/** Transforma as linhas dos arquivos em registros, em ordem e um por vez. */
public final class LeitorRegistros {

    private final InferenciaAno anos;
    private final MontadorDeRegistros montador;
    private long linhas;
    private long semCabecalho;

    private LeitorRegistros(InferenciaAno anos, Consumer<Registro> saida) {
        this.anos = anos;
        this.montador = new MontadorDeRegistros(saida);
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
        leitor.montador.liberar();
        return new ResumoLeitura(leitor.linhas, leitor.semCabecalho);
    }

    /**
     * A linha sem data, host e processo, como em {@link Registro#corpo}.
     *
     * @param linha já limpa; se não tiver cabeçalho, volta inteira
     */
    public static String semCabecalho(String linha) {
        return CabecalhoSyslog.ler(linha).map(MontadorDeRegistros::corpo).orElse(linha);
    }

    private void receber(Linha linha) {
        linhas++;
        if (!montador.receber(linha, this::horario)) {
            semCabecalho++;
        }
    }

    private Optional<LocalDateTime> horario(CabecalhoSyslog.Momento momento) {
        return switch (momento) {
            case CabecalhoSyslog.Completo completo -> Optional.of(completo.horario());
            case CabecalhoSyslog.SemAno semAno -> anos.datar(semAno.dia()).map(data -> data.atTime(semAno.hora()));
        };
    }
}
