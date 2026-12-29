package logspec.motor.leitura;

import java.time.LocalDateTime;
import java.util.Optional;

/** Transforma em registros as linhas de um log que chega aos poucos. */
public final class LeitorContinuo {

    /** O que o leitor encontra, na ordem das linhas. */
    public interface Saida {

        void registro(Registro registro);

        /** Uma linha que já foi processada mostra que horas eram naquele host. */
        void relogio(String host, LocalDateTime horario);

        /** @param registro número da linha do registro a que a linha em branco se segue */
        void emBranco(long numero, long registro);

        /** Linha sem cabeçalho ou em branco, sem um registro aberto antes dela. */
        void semRegistro(long numero);
    }

    private final Saida saida;
    private final MontadorDeRegistros montador;

    public LeitorContinuo(Saida saida) {
        this.saida = saida;
        this.montador = new MontadorDeRegistros(saida::registro);
    }

    public void receber(LinhaDatada linha) {
        String texto = Limpeza.limpar(linha.texto());
        if (linha.processada()) {
            CabecalhoSyslog.ler(texto).filter(c -> horario(c.momento(), linha).isPresent()).ifPresent(cabecalho -> {
                montador.liberar();
                saida.relogio(cabecalho.host(), linha.horario());
            });
        } else if (texto.isBlank()) {
            if (montador.pendente() == null) {
                saida.semRegistro(linha.numero());
            } else {
                saida.emBranco(linha.numero(), montador.pendente().linha());
            }
        } else if (!montador.receber(new Linha(0, linha.numero(), texto), momento -> horario(momento, linha))) {
            saida.semRegistro(linha.numero());
        }
    }

    /** O último registro não recebe mais nada. */
    public void concluir() {
        montador.liberar();
    }

    /** Uma data que não existe naquele ano recebeu o horário da linha anterior, e então não bate com a escrita. */
    private static Optional<LocalDateTime> horario(CabecalhoSyslog.Momento momento, LinhaDatada linha) {
        LocalDateTime horario = linha.horario();
        boolean vale = switch (momento) {
            case CabecalhoSyslog.Completo completo -> true;
            case CabecalhoSyslog.SemAno semAno -> semAno.dia().isValidYear(horario.getYear())
                    && semAno.dia().atYear(horario.getYear()).atTime(semAno.hora()).equals(horario);
        };
        return vale ? Optional.of(horario) : Optional.empty();
    }
}
