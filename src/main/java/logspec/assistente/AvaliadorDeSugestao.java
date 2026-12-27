package logspec.assistente;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import logspec.analise.ConsultaEventos.EventoParaRegra;
import logspec.motor.cabecalho.CorpoReconhecido;
import logspec.motor.modelo.Casar;
import logspec.motor.modelo.Elemento;
import logspec.motor.modelo.Regra;
import logspec.motor.padrao.CompiladorPadrao;
import logspec.motor.regra.AplicadorRegras;
import logspec.motor.validacao.Problema;
import logspec.regras.ValidacaoRegras;

/** Diz se uma regra sugerida serve: válida no conjunto e casando com todas as mensagens escolhidas. */
final class AvaliadorDeSugestao {

    private final ValidacaoRegras validacao = new ValidacaoRegras();
    private final ObjectNode conjunto;
    private final List<EventoParaRegra> escolhidos;

    /**
     * @param conjunto as regras em que a sugestão entraria, no fim da lista
     * @param escolhidos as mensagens com que a regra precisa casar
     */
    AvaliadorDeSugestao(ObjectNode conjunto, List<EventoParaRegra> escolhidos) {
        this.conjunto = conjunto;
        this.escolhidos = List.copyOf(escolhidos);
    }

    /**
     * @param regra nula se for inválida
     * @param erros o que impede a sugestão de servir, sem trechos do log
     * @param naoCasaram mensagens do log
     */
    record Avaliacao(Regra regra, List<String> erros, List<String> avisos, List<String> naoCasaram) {

        boolean serve() {
            return erros.isEmpty();
        }
    }

    Avaliacao avaliar(ConversorDeSugestao.Convertida convertida) {
        List<String> erros = new ArrayList<>(convertida.erros());
        ObjectNode completo = conjunto.deepCopy();
        int posicao = completo.withArray("regras").size();
        completo.withArray("regras").add(convertida.regra());
        ValidacaoRegras.Resultado resultado = validacao.validar(completo.toString());
        String caminho = "regras[" + posicao + "]";
        List<String> avisos = new ArrayList<>();
        for (Problema problema : resultado.problemas()) {
            if (!problema.aviso()) {
                erros.add(descrever(problema, caminho));
            } else if (problema.caminho().equals(caminho)) {
                avisos.add(problema.mensagem());
            }
        }
        if (!resultado.valido()) {
            return new Avaliacao(null, erros, avisos, List.of());
        }

        Regra regra = resultado.conjunto().regras().get(posicao);
        if (regra.padrao().stream().noneMatch(e -> e instanceof Elemento.Fixo f && !f.texto().isBlank())) {
            erros.add("O padrão não tem nenhum texto fixo, então casaria com quase qualquer mensagem");
        }
        AplicadorRegras sozinha = new AplicadorRegras(List.of(regra));
        List<String> naoCasaram = escolhidos.stream().filter(e -> !casa(sozinha, e))
                .map(EventoParaRegra::mensagem).toList();
        if (!naoCasaram.isEmpty()) {
            erros.add("A regra não casa com " + naoCasaram.size() + " de " + escolhidos.size() + " mensagens. "
                    + ondeFalha(regra.padrao(), naoCasaram.getFirst()));
        }
        // A sugestão entra com prioridade normal, no fim da lista: só as de prioridade baixa vêm depois dela.
        AplicadorRegras outras = new AplicadorRegras(resultado.conjunto().regras().subList(0, posicao).stream()
                .filter(r -> r.prioridade() != Regra.Prioridade.BAIXA).toList());
        escolhidos.stream().flatMap(e -> aplicar(outras, e).stream()).distinct().forEach(id -> avisos.add(
                "A regra \"" + id + "\", da versão mais nova, já reconhece mensagens escolhidas e é testada antes"));
        return new Avaliacao(regra, erros, avisos, naoCasaram);
    }

    static boolean casa(AplicadorRegras regras, EventoParaRegra evento) {
        return !aplicar(regras, evento).isEmpty();
    }

    private static List<String> aplicar(AplicadorRegras regras, EventoParaRegra evento) {
        CorpoReconhecido corpo =
                new CorpoReconhecido(evento.cabecalhoInterno(), Map.of(), null, null, evento.mensagem());
        return regras.aplicar(evento.processo(), corpo, evento.agrupamento()).map(a -> a.regra().id()).stream()
                .toList();
    }

    private static String descrever(Problema problema, String regra) {
        String local = problema.caminho().startsWith(regra + ".")
                ? problema.caminho().substring(regra.length() + 1)
                : problema.caminho();
        return (local.isEmpty() ? "" : local + ": ") + problema.mensagem();
    }

    /** Conta como no {@code padrao}: a partir de 1, sem as partes vazias que a conversão tirou. */
    private static String ondeFalha(List<Elemento> padrao, String mensagem) {
        String texto = mensagem.stripLeading();
        for (int partes = 1; partes <= padrao.size(); partes++) {
            if (CompiladorPadrao.compilar(padrao.subList(0, partes), Casar.INICIO).casar(texto).isEmpty()) {
                return "Na primeira delas, a falha começa na parte " + partes + ", "
                        + descrever(padrao.get(partes - 1));
            }
        }
        return "Na primeira delas, sobra texto no fim que nenhuma parte cobre";
    }

    /** Sem o texto fixo: ele costuma ser cópia do log, e esta frase volta ao modelo fora do bloco de dados. */
    private static String descrever(Elemento elemento) {
        return switch (elemento) {
            case Elemento.Fixo fixo -> "um texto fixo";
            case Elemento.Variavel variavel -> "a variável \"" + variavel.nome() + "\"";
            case Elemento.Espaco espaco -> "o espaço";
            case Elemento.UmDe umDe -> "a lista de opções";
            case Elemento.Opcional opcional -> "o trecho opcional";
        };
    }
}
