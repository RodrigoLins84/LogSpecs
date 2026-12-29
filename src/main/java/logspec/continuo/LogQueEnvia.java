package logspec.continuo;

import jakarta.enterprise.context.RequestScoped;

/** Quem fez o pedido, segundo a chave conferida por {@link FiltroDaChave}. */
@RequestScoped
public class LogQueEnvia {

    private String chaveSha256;

    void identificar(String chaveSha256) {
        this.chaveSha256 = chaveSha256;
    }

    String chaveSha256() {
        if (chaveSha256 == null) {
            throw new IllegalStateException("O pedido não passou pela conferência da chave");
        }
        return chaveSha256;
    }
}
