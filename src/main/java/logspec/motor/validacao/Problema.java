package logspec.motor.validacao;

/**
 * Algo errado em um conjunto de regras.
 *
 * @param caminho campo com o problema, por exemplo {@code regras[2].padrao[1].nome}; vazio quando é o documento inteiro
 * @param mensagem explicação em português, para mostrar ao usuário
 */
public record Problema(String caminho, Codigo codigo, String mensagem) {

    /** Códigos de {@code docs/02-regras-json.md}. */
    public enum Codigo {
        JSON_INVALIDO,
        SCHEMA,
        ID_REPETIDO,
        VARIAVEL_REPETIDA,
        REFERENCIA_INEXISTENTE,
        PADRAO_SEM_ANCORA,
        HEARTBEAT_REGRA_INATIVA,
        REGRA_ENCOBERTA
    }

    /** Avisos não impedem salvar nem usar as regras. */
    public boolean aviso() {
        return codigo == Codigo.REGRA_ENCOBERTA;
    }
}
