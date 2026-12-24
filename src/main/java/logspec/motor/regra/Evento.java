package logspec.motor.regra;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.LongStream;
import java.util.stream.Stream;
import logspec.motor.agrupamento.Fechamento;
import logspec.motor.leitura.Linha;
import logspec.motor.leitura.Registro;
import logspec.motor.modelo.Severidade;

/**
 * Um registro, ou vários juntados por um agrupamento, já classificado.
 *
 * @param registro o da primeira linha
 * @param juntados os outros registros do grupo, em ordem
 * @param agrupamento id do agrupamento, ou nulo se o evento não for um grupo
 * @param cabecalhoInterno id do cabeçalho interno, ou nulo se nenhum casou
 * @param mensagem corpo sem o cabeçalho interno
 * @param nivel nível como está no log, ou nulo
 * @param regra id da regra que casou, ou nulo se nenhuma casou
 * @param categoria a da regra, ou {@link #NAO_RECONHECIDO}
 * @param campos variáveis das continuações do grupo e do padrão da regra
 * @param fechamento por que o grupo {@code inicio_fim} fechou; nulo nos outros eventos
 */
public record Evento(
        Registro registro,
        List<Registro> juntados,
        String agrupamento,
        String cabecalhoInterno,
        String mensagem,
        String nivel,
        String regra,
        String categoria,
        Severidade severidade,
        Map<String, String> campos,
        Fechamento fechamento) {

    public static final String NAO_RECONHECIDO = "NAO_RECONHECIDO";

    public Evento {
        juntados = List.copyOf(juntados);
        campos = Collections.unmodifiableMap(new LinkedHashMap<>(campos));
    }

    /** Números de todas as linhas do evento nos arquivos originais, inclusive as sem cabeçalho do syslog. */
    public List<Long> linhas() {
        return Stream.concat(Stream.of(registro), juntados.stream())
                .flatMapToLong(r -> LongStream.concat(
                        LongStream.of(r.linha()), r.continuacoes().stream().mapToLong(Linha::numero)))
                .boxed().toList();
    }

    public boolean reconhecido() {
        return regra != null;
    }
}
