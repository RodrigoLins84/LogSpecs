package logspec.enviador;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.Path;
import java.time.Duration;

/** Envia o que há de novo em um log e termina. Serve para o cron e para a linha de comando. */
public final class Principal {

    static final int SUCESSO = 0;
    static final int FALHA = 1;

    /** Só para os testes não esperarem tanto. */
    static final String PROPRIEDADE_DA_ESPERA = "logspec.enviador.espera";
    private static final long PRIMEIRA_ESPERA_MS = 2000;

    private Principal() {
    }

    public static void main(String[] args) {
        // No cron não há idioma definido, e os acentos sairiam como "?".
        PrintStream saida = new PrintStream(System.out, true, StandardCharsets.UTF_8);
        PrintStream erros = new PrintStream(System.err, true, StandardCharsets.UTF_8);
        System.exit(executar(args, saida, erros));
    }

    static int executar(String[] args, PrintStream saida, PrintStream erros) {
        if (args.length != 1) {
            erros.println("Uso: java -Xmx64m -jar enviador.jar CONFIGURACAO.properties");
            return FALHA;
        }
        Relato relato = new Relato(saida, erros);
        try {
            Configuracao configuracao = Configuracao.ler(Path.of(args[0]));
            try (Trava trava = Trava.pegar(configuracao.estado())) {
                if (trava == null) {
                    saida.println("Outra execução ainda está enviando este log");
                    return SUCESSO;
                }
                enviar(configuracao, relato);
            }
            relato.resumir();
            return SUCESSO;
        } catch (FalhaException e) {
            relato.falhar(e.getMessage());
        } catch (AccessDeniedException e) {
            relato.falhar("Sem permissão para ler " + e.getFile()
                    + ". No Debian e no Armbian, o usuário precisa estar no grupo adm");
        } catch (IOException e) {
            relato.falhar("Não consegui ler o log: " + e);
        }
        return FALHA;
    }

    private static void enviar(Configuracao configuracao, Relato relato) throws IOException, FalhaException {
        ArquivosDoLog arquivos = new ArquivosDoLog(configuracao.arquivo(), configuracao.rotacionados(), relato);
        ClienteDoServidor servidor = new ClienteDoServidor(configuracao.servidor(), configuracao.chave(),
                Duration.ofMillis(Long.getLong(PROPRIEDADE_DA_ESPERA, PRIMEIRA_ESPERA_MS)));
        new Envio(arquivos, new Estado(configuracao.estado()), servidor, relato).executar();
    }
}
