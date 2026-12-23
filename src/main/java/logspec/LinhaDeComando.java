package logspec;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import logspec.motor.Analisador;
import logspec.motor.ConjuntoRegrasCompilado;
import logspec.motor.leitura.FonteLinhas;
import logspec.motor.resultado.ResultadoAnalise;
import logspec.motor.validacao.Problema;
import logspec.regras.ValidacaoRegras;
import logspec.relatorio.RelatorioJson;
import logspec.relatorio.RelatorioTexto;

/** Análise pela linha de comando. O relatório vai para a saída padrão; avisos e erros, para a saída de erros. */
final class LinhaDeComando {

    static final int SUCESSO = 0;
    static final int FALHA = 1;
    static final int USO_INCORRETO = 2;

    private static final String USO = """
            Uso: java -jar quarkus-run.jar analisar --regras REGRAS.json [--data AAAA-MM-DD] [--texto] ARQUIVO...

              --regras  arquivo JSON com as regras
              --data    data de referência; sem ela, vale a data de modificação do último arquivo
              --texto   relatório em texto, em vez de JSON

            Informe os arquivos de log do mais antigo para o mais novo. Aceita .gz.""";

    private final PrintStream saida;
    private final PrintStream erros;

    LinhaDeComando(PrintStream saida, PrintStream erros) {
        this.saida = saida;
        this.erros = erros;
    }

    private record Opcoes(Path regras, LocalDate data, boolean texto, List<Path> arquivos) {
    }

    private static final class UsoIncorretoException extends Exception {
        private static final long serialVersionUID = 1L;

        UsoIncorretoException(String mensagem) {
            super(mensagem);
        }
    }

    /** @return o código de saída do processo */
    int analisar(List<String> argumentos) {
        try {
            Opcoes opcoes = ler(argumentos);
            ValidacaoRegras.Resultado validacao = new ValidacaoRegras().validar(Files.readString(opcoes.regras()));
            validacao.problemas().forEach(p -> erros.println(descrever(p)));
            if (!validacao.valido()) {
                return FALHA;
            }
            ResultadoAnalise resultado = Analisador.analisar(ConjuntoRegrasCompilado.compilar(validacao.conjunto()),
                    opcoes.arquivos().stream().map(FonteLinhas::deArquivo).toList(), opcoes.data(), evento -> { });
            saida.println(opcoes.texto()
                    ? new RelatorioTexto().escrever(resultado).stripTrailing()
                    : new RelatorioJson().escrever(resultado));
            return SUCESSO;
        } catch (UsoIncorretoException e) {
            erros.println(e.getMessage());
            erros.println();
            erros.println(USO);
            return USO_INCORRETO;
        } catch (IOException e) {
            erros.println("Falha ao ler os arquivos: " + e);
            return FALHA;
        }
    }

    private static String descrever(Problema p) {
        return (p.aviso() ? "Aviso" : "Erro") + " nas regras: " + (p.caminho().isEmpty() ? "" : p.caminho() + ": ")
                + p.mensagem() + " (" + p.codigo() + ")";
    }

    private static Opcoes ler(List<String> argumentos) throws UsoIncorretoException, IOException {
        Path regras = null;
        LocalDate data = null;
        boolean texto = false;
        List<Path> arquivos = new ArrayList<>();
        Iterator<String> resto = argumentos.iterator();
        while (resto.hasNext()) {
            String argumento = resto.next();
            switch (argumento) {
                case "--regras" -> regras = arquivo(valor(argumento, resto));
                case "--data" -> data = data(valor(argumento, resto));
                case "--texto" -> texto = true;
                default -> {
                    if (argumento.startsWith("--")) {
                        throw new UsoIncorretoException("Opção desconhecida: " + argumento);
                    }
                    arquivos.add(arquivo(argumento));
                }
            }
        }
        if (regras == null) {
            throw new UsoIncorretoException("Falta --regras");
        }
        if (arquivos.isEmpty()) {
            throw new UsoIncorretoException("Falta o arquivo de log");
        }
        if (data == null) {
            data = LocalDate.ofInstant(
                    Files.getLastModifiedTime(arquivos.getLast()).toInstant(), ZoneId.systemDefault());
        }
        return new Opcoes(regras, data, texto, arquivos);
    }

    private static String valor(String opcao, Iterator<String> resto) throws UsoIncorretoException {
        if (!resto.hasNext()) {
            throw new UsoIncorretoException("Falta o valor de " + opcao);
        }
        return resto.next();
    }

    private static LocalDate data(String texto) throws UsoIncorretoException {
        try {
            return LocalDate.parse(texto);
        } catch (DateTimeParseException e) {
            throw new UsoIncorretoException("Data inválida: " + texto + ". Use AAAA-MM-DD");
        }
    }

    /** O log é lido duas vezes, então um pipe não serve. */
    private static Path arquivo(String nome) throws UsoIncorretoException {
        try {
            Path arquivo = Path.of(nome);
            if (Files.isRegularFile(arquivo) && Files.isReadable(arquivo)) {
                return arquivo;
            }
        } catch (InvalidPathException e) {
            // cai na mensagem abaixo
        }
        throw new UsoIncorretoException("Não é um arquivo que possa ser lido: " + nome);
    }
}
