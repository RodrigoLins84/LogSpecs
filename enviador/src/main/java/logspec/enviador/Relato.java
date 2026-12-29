package logspec.enviador;

import java.io.PrintStream;

/** O que o usuário lê: o resumo na saída padrão, e os avisos na de erro, que o cron pode mandar por e-mail. */
final class Relato {

    private final PrintStream saida;
    private final PrintStream erros;
    private long linhas;
    private long paginas;

    Relato(PrintStream saida, PrintStream erros) {
        this.saida = saida;
        this.erros = erros;
    }

    void enviada(Pagina pagina) {
        paginas++;
        linhas += pagina.linhas().size();
        if (pagina.linhas().stream().anyMatch(Linha::cortada)) {
            avisar("Uma linha com mais de 1 MB foi dividida em pedaços. A contagem de linhas no servidor fica maior que"
                    + " a do arquivo");
        }
    }

    void avisar(String aviso) {
        erros.println("Aviso: " + aviso);
    }

    void falhar(String motivo) {
        resumir();
        erros.println("Erro: " + motivo);
    }

    void resumir() {
        saida.println(linhas == 0 ? "Nada novo para enviar"
                : "Linhas enviadas: " + linhas + ", em " + paginas + (paginas == 1 ? " página" : " páginas"));
    }
}
