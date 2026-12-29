package logspec.enviador;

import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Até onde o envio chegou, como o servidor informou. A data fica como texto, porque precisa voltar ao servidor
 * exatamente igual.
 */
final class Marcador {

    private final String arquivo;
    private final long posicao;
    private final String dataUltimaLinha;
    private final LocalDateTime data;

    /** @throws DateTimeException se a data não for válida */
    Marcador(String arquivo, long posicao, String dataUltimaLinha) {
        this.arquivo = Objects.requireNonNull(arquivo);
        this.posicao = posicao;
        this.dataUltimaLinha = Objects.requireNonNull(dataUltimaLinha);
        this.data = LocalDateTime.parse(dataUltimaLinha);
    }

    String arquivo() {
        return arquivo;
    }

    long posicao() {
        return posicao;
    }

    String dataUltimaLinha() {
        return dataUltimaLinha;
    }

    LocalDateTime data() {
        return data;
    }

    @Override
    public boolean equals(Object outro) {
        return outro instanceof Marcador && arquivo.equals(((Marcador) outro).arquivo)
                && posicao == ((Marcador) outro).posicao && data.equals(((Marcador) outro).data);
    }

    @Override
    public int hashCode() {
        return Objects.hash(arquivo, posicao, data);
    }

    @Override
    public String toString() {
        return arquivo + "@" + posicao + " " + dataUltimaLinha;
    }
}
