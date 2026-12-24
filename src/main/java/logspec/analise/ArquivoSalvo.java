package logspec.analise;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.UUID;

/** Arquivo de uma análise. Análises reprocessadas apontam para o mesmo {@code caminho}. */
@Entity
@Table(name = "arquivo_log")
public class ArquivoSalvo {

    @Id
    public UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "analise_id")
    public AnaliseSalva analise;

    /** A partir de 0, do mais antigo para o mais novo. */
    public int ordem;

    /** Só para mostrar. Nunca é usado como caminho. */
    public String nome;

    public String sha256;

    /** Em bytes, como foi enviado. */
    public long tamanho;

    /** Nome no disco, dentro da pasta de {@link ArmazemArquivos}. */
    public String caminho;
}
