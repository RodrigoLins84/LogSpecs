package logspec.motor.modelo;

import java.util.List;

/** Classifica uma mensagem. Sem {@code ativa}, a regra vale; sem {@code relatorio}, só conta. */
public record Regra(
        String id,
        String nome,
        Boolean ativa,
        String categoria,
        SeveridadeRegra severidade,
        Prioridade prioridade,
        Condicoes quando,
        Casar casar,
        List<Elemento> padrao,
        Relatorio relatorio) {

    public enum SeveridadeRegra {
        CRITICO,
        ERRO,
        AVISO,
        INFO,
        DO_NIVEL
    }

    /** Na ordem em que as regras são testadas. */
    public enum Prioridade {
        ALTA,
        NORMAL,
        BAIXA
    }

    /** Todas as condições informadas precisam valer. */
    public record Condicoes(List<String> processos, String cabecalhoInterno, String agrupamento) {

        static final Condicoes NENHUMA = new Condicoes(List.of(), null, null);

        public Condicoes {
            processos = Listas.copiar(processos);
        }
    }

    public record Relatorio(Acao acao, String campo, String frase) {

        static final Relatorio CONTAR = new Relatorio(Acao.CONTAR, null, null);

        public enum Acao {
            CONTAR,
            LISTAR,
            DISTRIBUICAO,
            IGNORAR
        }
    }

    public Regra {
        ativa = ativa == null || ativa;
        quando = quando == null ? Condicoes.NENHUMA : quando;
        casar = casar == null ? Casar.TUDO : casar;
        padrao = Listas.copiar(padrao);
        relatorio = relatorio == null ? Relatorio.CONTAR : relatorio;
    }

    /** A mesma regra, ligada: para testar uma que ainda está inativa. */
    public Regra comoAtiva() {
        return new Regra(id, nome, true, categoria, severidade, prioridade, quando, casar, padrao, relatorio);
    }
}
