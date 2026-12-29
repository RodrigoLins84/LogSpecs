package logspec.continuo;

/** Onde está uma linha no processamento (docs/09-log-continuo.md). */
public enum SituacaoDaLinha {
    /** À espera das regras, ou de um grupo que ainda pode crescer. */
    NAO_PROCESSADA,
    /** Faz parte de um evento que uma regra reconheceu. */
    PROCESSADA,
    /** Passou pelas regras e nenhuma casou. */
    SEM_REGRA
}
