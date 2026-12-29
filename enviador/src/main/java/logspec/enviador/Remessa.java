package logspec.enviador;

import java.io.IOException;
import java.time.LocalDateTime;

/** Envia as páginas de um arquivo, uma por vez, e guarda o marcador depois de cada uma. */
final class Remessa {

    private final ClienteDoServidor servidor;
    private final Estado estado;
    private final Relato relato;

    Remessa(ClienteDoServidor servidor, Estado estado, Relato relato) {
        this.servidor = servidor;
        this.estado = estado;
        this.relato = relato;
    }

    /** Como terminou o envio de um arquivo. */
    static final class Resultado {
        private final boolean completo;
        private final boolean avancou;
        private final Marcador marcador;

        private Resultado(boolean completo, boolean avancou, Marcador marcador) {
            this.completo = completo;
            this.avancou = avancou;
            this.marcador = marcador;
        }

        /** @return falso se o servidor estava em outro ponto, e é preciso recomeçar do marcador dele */
        boolean completo() {
            return completo;
        }

        /** @return se alguma página foi gravada */
        boolean avancou() {
            return avancou;
        }

        /** @return nulo se o servidor ainda não tem nada */
        Marcador marcador() {
            return marcador;
        }
    }

    /**
     * @param marcador nulo no primeiro envio
     * @param dataReferencia só no primeiro envio
     */
    Resultado enviar(LeitorDeLinhas leitor, String arquivo, Marcador marcador, LocalDateTime dataReferencia)
            throws IOException, FalhaException {
        Paginador paginador = new Paginador(leitor);
        Marcador atual = marcador;
        boolean avancou = false;
        for (Pagina pagina = paginador.proxima(); pagina != null; pagina = paginador.proxima()) {
            ClienteDoServidor.Recibo recibo = servidor.enviar(
                    Json.pagina(atual, atual == null ? dataReferencia : null, arquivo, pagina));
            guardar(recibo.marcador());
            if (!recibo.gravada()) {
                return new Resultado(false, avancou, recibo.marcador());
            }
            relato.enviada(pagina);
            atual = recibo.marcador();
            avancou = true;
        }
        return new Resultado(true, avancou, atual);
    }

    private void guardar(Marcador marcador) throws FalhaException {
        if (marcador == null) {
            estado.apagar();
        } else {
            estado.gravar(marcador);
        }
    }
}
