package logspec.motor;

import java.util.List;
import logspec.motor.regra.Evento;

/** Recebe o que o {@link AnalisadorContinuo} já pode dar como definitivo. */
public interface SaidaContinua {

    /**
     * Um evento fechado. Eles saem na ordem da primeira linha.
     *
     * @param linhas números de todas as linhas do evento, em ordem, inclusive as em branco que vieram no meio dele
     */
    void evento(Evento evento, List<Long> linhas);

    /** Linha em branco ou sem cabeçalho cujo registro já foi entregue antes, ou que nunca teve um. */
    void semRegistro(long numero);
}
