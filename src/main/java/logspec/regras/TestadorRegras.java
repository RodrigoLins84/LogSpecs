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
import logspec.motor.leitura.FonteLinhas;
import logspec.motor.leitura.LeitorLinhas;
import logspec.motor.leitura.Registro;
import logspec.motor.modelo.ConjuntoRegras;
import logspec.motor.modelo.Severidade;
import logspec.motor.padrao.PadraoCompilado.Posicao;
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

    /** @param regra a que venceu, ou nula se nenhuma casou */
    public record EventoTestado(List<Long> linhas, String regra, String categoria, Severidade severidade,
            String cabecalhoInterno, String agrupamento, String mensagem, Map<String, String> campos,
            List<Destaque> destaques) {
    }

    /**
     * Trecho de {@link LinhaTestada#texto} de onde saiu um campo. As posições contam como no Java e no JavaScript, em
     * unidades UTF-16.
     */
    public record Destaque(long linha, String campo, int inicio, int fim) {
    }

    static Teste testar(ConjuntoRegras conjunto, List<String> linhas, LocalDate dataReferencia) {
        ConjuntoRegrasCompilado regras = ConjuntoRegrasCompilado.compilar(conjunto);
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
                    regras, fonte, dataReferencia, evento -> eventos.add(testado(regras, evento, textos)));
            return new Teste(limpas, eventos, resultado.totais().linhasSemCabecalho());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static EventoTestado testado(ConjuntoRegrasCompilado regras, Evento evento, Map<Long, String> textos) {
        List<Destaque> destaques = new ArrayList<>();
        Registro primeiro = evento.registro();
        if (evento.reconhecido()) {
            // A mensagem é o fim do corpo: o que sobra depois do cabeçalho interno.
            int inicio = inicioDoCorpo(primeiro, textos)
                    + primeiro.corpo().length() - evento.mensagem().length();
            destacar(destaques, primeiro.linha(), inicio, regras.regras().posicoes(evento.regra(), evento.mensagem()));
        }
        regras.agrupamentos().stream().filter(a -> a.id().equals(evento.agrupamento())).forEach(grupo -> {
            for (Registro junto : evento.juntados()) {
                destacar(destaques, junto.linha(), inicioDoCorpo(junto, textos), grupo.posicoes(junto.corpo()));
            }
        });
        return new EventoTestado(evento.linhas(), evento.regra(), evento.categoria(), evento.severidade(),
                evento.cabecalhoInterno(), evento.agrupamento(), evento.mensagem(), evento.campos(), destaques);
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
