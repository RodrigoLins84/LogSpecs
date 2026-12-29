package logspec.enviador;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;

/** Fala com a recepção do servidor. Falhas passageiras são tentadas de novo; as outras param o envio. */
final class ClienteDoServidor {

    static final int TENTATIVAS = 4;

    private static final int FATOR_DA_ESPERA = 4;
    private static final Duration LIMITE_DA_CONEXAO = Duration.ofSeconds(10);
    /** Uma página de vários MB por uma VPN lenta demora. */
    private static final Duration LIMITE_DA_RESPOSTA = Duration.ofMinutes(2);
    private static final int OK = 200;
    private static final int CONFLITO = 409;
    private static final int ERRO_DO_SERVIDOR = 500;
    private static final int MAXIMO_DETALHE = 300;

    private final HttpClient http = HttpClient.newBuilder()
            // Com HTTP/2, o Java pediria a troca de protocolo no primeiro envio.
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(LIMITE_DA_CONEXAO)
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
    private final URI servidor;
    private final String chave;
    private final Duration primeiraEspera;

    /** @param primeiraEspera antes da segunda tentativa; as seguintes são cada vez maiores */
    ClienteDoServidor(URI servidor, String chave, Duration primeiraEspera) {
        this.servidor = servidor;
        this.chave = chave;
        this.primeiraEspera = primeiraEspera;
    }

    /** O que o servidor respondeu a uma página. */
    static final class Recibo {
        private final boolean gravada;
        private final Marcador marcador;

        private Recibo(boolean gravada, Marcador marcador) {
            this.gravada = gravada;
            this.marcador = marcador;
        }

        /** @return falso se a página não continua de onde o servidor parou */
        boolean gravada() {
            return gravada;
        }

        /** @return o do servidor, que é nulo se ele ainda não tiver nada */
        Marcador marcador() {
            return marcador;
        }
    }

    /** @return nulo se o servidor ainda não recebeu nada deste log */
    Marcador marcador() throws FalhaException {
        HttpResponse<byte[]> resposta = pedir(pedido("/api/recepcao/marcador").GET().build());
        if (resposta.statusCode() != OK) {
            throw recusa(resposta);
        }
        return ler(resposta).marcador();
    }

    Recibo enviar(byte[] pagina) throws FalhaException {
        HttpResponse<byte[]> resposta = pedir(pedido("/api/recepcao/paginas")
                .header("Content-Type", "application/json")
                .POST(BodyPublishers.ofByteArray(pagina)).build());
        if (resposta.statusCode() != OK && resposta.statusCode() != CONFLITO) {
            throw recusa(resposta);
        }
        boolean gravada = resposta.statusCode() == OK;
        Marcador marcador = ler(resposta).marcador();
        if (gravada && marcador == null) {
            throw new FalhaException("O servidor respondeu sem o marcador. O endereço " + servidor + " é o do logspec?");
        }
        return new Recibo(gravada, marcador);
    }

    private HttpRequest.Builder pedido(String caminho) {
        return HttpRequest.newBuilder(servidor.resolve(caminho)).timeout(LIMITE_DA_RESPOSTA)
                .header("Authorization", "Bearer " + chave).header("Accept", "application/json");
    }

    /**
     * Repetir é seguro: se a página já foi gravada e só a resposta se perdeu, o servidor devolve 409 com o marcador
     * certo.
     */
    private HttpResponse<byte[]> pedir(HttpRequest pedido) throws FalhaException {
        long espera = primeiraEspera.toMillis();
        for (int tentativa = 1;; tentativa++) {
            FalhaException falha;
            try {
                HttpResponse<byte[]> resposta = http.send(pedido, BodyHandlers.ofByteArray());
                if (resposta.statusCode() < ERRO_DO_SERVIDOR) {
                    return resposta;
                }
                falha = recusa(resposta);
            } catch (IOException e) {
                falha = new FalhaException("Não consegui falar com " + servidor + ": " + e, e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new FalhaException("Envio interrompido", e);
            }
            if (tentativa == TENTATIVAS) {
                throw falha;
            }
            esperar(espera);
            espera *= FATOR_DA_ESPERA;
        }
    }

    private static void esperar(long milissegundos) throws FalhaException {
        try {
            Thread.sleep(milissegundos);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new FalhaException("Envio interrompido", e);
        }
    }

    private Json.Resposta ler(HttpResponse<byte[]> resposta) throws FalhaException {
        try {
            return Json.ler(resposta.body());
        } catch (IOException e) {
            throw new FalhaException("Não entendi a resposta de " + servidor + ". O endereço é o do logspec?", e);
        }
    }

    private FalhaException recusa(HttpResponse<byte[]> resposta) {
        String detalhe;
        try {
            detalhe = Json.ler(resposta.body()).detalhe();
        } catch (IOException e) {
            detalhe = null;
        }
        String motivo = detalhe == null ? "" : ": " + detalhe.replaceAll("\\p{Cntrl}", " ")
                .substring(0, Math.min(detalhe.length(), MAXIMO_DETALHE));
        return new FalhaException("O servidor " + servidor + " respondeu " + resposta.statusCode() + motivo);
    }
}
