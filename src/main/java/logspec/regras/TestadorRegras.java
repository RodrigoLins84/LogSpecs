package logspec.regras;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import logspec.motor.Analisador;
import logspec.motor.ConjuntoRegrasCompilado;
import logspec.motor.cabecalho.CorpoReconhecido;
import logspec.motor.leitura.FonteLinhas;
import logspec.motor.leitura.LeitorLinhas;
import logspec.motor.leitura.Registro;
import logspec.motor.modelo.ConjuntoRegras;
import logspec.motor.modelo.Regra;
import logspec.motor.modelo.Severidade;
import logspec.motor.padrao.PadraoCompilado.Posicao;
import logspec.motor.regra.AplicadorRegras;
import logspec.motor.regra.Evento;
import logspec.motor.resultado.ResultadoAnalise;

/** Aplica regras a poucas linhas, com o mesmo motor das análises, e mostra onde está cada campo. */
public final class TestadorRegras {

    private TestadorRegras() {
    }

    /**
     * @param linhas já sem cores ANSI, como o motor as vê; as em branco ficam de fora
     * @param linhasSemCabecalho linhas do começo que não puderam se juntar a nenhum evento
     */
    public record Teste(List<LinhaTestada> linhas, List<EventoTestado> eventos, long linhasSemCabecalho) {
    }

    /** @param numero posição na lista enviada, a partir de 1 */
    public record LinhaTestada(long numero, String texto) {
    }

    /**
     * @param regra a que venceu, ou nula se nenhuma casou
     * @param regraTestada só se a regra em teste também casa com o evento, mas não é a que venceu
     */
    public record EventoTestado(List<Long> linhas, String regra, String categoria, Severidade severidade,
            String cabecalhoInterno, String agrupamento, String mensagem, Map<String, String> campos,
            List<Destaque> destaques, RegraPreterida regraTestada) {
    }

    /** O que a regra em teste extrairia se as outras não existissem. */
    public record RegraPreterida(Map<String, String> campos, List<Destaque> destaques) {
    }

    /**
     * Trecho de {@link LinhaTestada#texto} de onde saiu um campo. As posições contam como no Java e no JavaScript, em
     * unidades UTF-16.
     */
    public record Destaque(long linha, String campo, int inicio, int fim) {
    }

    /** @param regra a que o usuário está editando, ou nula */
    public static Teste testar(ConjuntoRegras conjunto, List<String> linhas, LocalDate dataReferencia, Regra regra) {
        ConjuntoRegrasCompilado regras = ConjuntoRegrasCompilado.compilar(conjunto);
        AplicadorRegras sozinha = regra == null ? null : new AplicadorRegras(List.of(regra.comoAtiva()));
        byte[] log = String.join("\n", linhas).getBytes(StandardCharsets.UTF_8);
        List<FonteLinhas> fonte = List.of(() -> new ByteArrayInputStream(log));
        Map<Long, String> textos = new HashMap<>();
        List<LinhaTestada> limpas = new ArrayList<>();
        List<EventoTestado> eventos = new ArrayList<>();
        try {
            LeitorLinhas.ler(fonte, linha -> {
                textos.put(linha.numero(), linha.texto());
                limpas.add(new LinhaTestada(linha.numero(), linha.texto()));
            });
            ResultadoAnalise resultado = Analisador.analisar(
                    regras, fonte, dataReferencia, evento -> eventos.add(testado(regras, sozinha, evento, textos)));
            return new Teste(limpas, eventos, resultado.totais().linhasSemCabecalho());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static EventoTestado testado(ConjuntoRegrasCompilado regras, AplicadorRegras sozinha, Evento evento,
            Map<Long, String> textos) {
        List<Destaque> destaques = new ArrayList<>();
        Registro primeiro = evento.registro();
        if (evento.reconhecido()) {
            destacar(destaques, primeiro.linha(), inicioDaMensagem(evento, textos), regras.regras().posicoes(evento.regra(), evento.mensagem()));
        }
        regras.agrupamentos().stream().filter(a -> a.id().equals(evento.agrupamento())).forEach(grupo -> {
            for (Registro junto : evento.juntados()) {
                destacar(destaques, junto.linha(), inicioDoCorpo(junto, textos), grupo.posicoes(junto.corpo()));
            }
        });
        return new EventoTestado(evento.linhas(), evento.regra(), evento.categoria(), evento.severidade(),
                evento.cabecalhoInterno(), evento.agrupamento(), evento.mensagem(), evento.campos(), destaques,
                preterida(sozinha, evento, textos));
    }

    private static RegraPreterida preterida(AplicadorRegras sozinha, Evento evento, Map<Long, String> textos) {
        if (sozinha == null) {
            return null;
        }
        CorpoReconhecido corpo =
                new CorpoReconhecido(evento.cabecalhoInterno(), Map.of(), null, null, evento.mensagem());
        return sozinha.aplicar(evento.registro().processo(), corpo, evento.agrupamento())
                .filter(aplicada -> !aplicada.regra().id().equals(evento.regra()))
                .map(aplicada -> {
                    List<Destaque> destaques = new ArrayList<>();
                    destacar(destaques, evento.registro().linha(), inicioDaMensagem(evento, textos),
                            sozinha.posicoes(aplicada.regra().id(), evento.mensagem()));
                    return new RegraPreterida(aplicada.campos(), destaques);
                }).orElse(null);
    }

    /** A mensagem é o fim do corpo: o que sobra depois do cabeçalho interno. */
    private static int inicioDaMensagem(Evento evento, Map<Long, String> textos) {
        Registro primeiro = evento.registro();
        return inicioDoCorpo(primeiro, textos) + primeiro.corpo().length() - evento.mensagem().length();
    }

    private static void destacar(List<Destaque> destaques, long linha, int inicio, Map<String, Posicao> posicoes) {
        posicoes.forEach((campo, p) ->
                destaques.add(new Destaque(linha, campo, inicio + p.inicio(), inicio + p.fim())));
    }

    /** O corpo vai até o fim da linha ou, em {@code message repeated N times: [ ... ]}, até o último colchete. */
    private static int inicioDoCorpo(Registro registro, Map<Long, String> textos) {
        String texto = textos.get(registro.linha());
        int fim = texto.endsWith(registro.corpo()) ? texto.length() : texto.lastIndexOf(']');
        return fim - registro.corpo().length();
    }
}
