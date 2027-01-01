package logspec.assistente;

import java.time.LocalDateTime;
import java.util.UUID;
import logspec.continuo.PainelDeLogs;
import logspec.erros.ErroApi;

/** De onde são as linhas de um pedido: uma análise ou um período de um log contínuo. */
sealed interface Origem {

    record DaAnalise(UUID id) implements Origem {
    }

    /** @param periodo em que se contam os outros eventos que a regra pega */
    record DoLog(UUID id, PainelDeLogs.Periodo periodo) implements Origem {
    }

    static Origem conferida(UUID analise, UUID log, LocalDateTime de, LocalDateTime ate) {
        exigirUma(analise, log);
        if (log != null) {
            return new DoLog(log, PainelDeLogs.Periodo.conferido(de, ate));
        }
        if (de != null || ate != null) {
            throw ErroApi.pedidoInvalido("\"de\" e \"ate\" só valem com \"logId\"");
        }
        return new DaAnalise(analise);
    }

    static void exigirUma(UUID analise, UUID log) {
        if ((analise == null) == (log == null)) {
            throw ErroApi.pedidoInvalido("Informe \"analiseId\" ou \"logId\", e só um deles");
        }
    }
}
