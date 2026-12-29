package logspec.enviador;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** O arquivo do log e os que o {@code logrotate} deixou ao lado, do mais antigo para o atual. */
final class ArquivosDoLog {

    /** {@code .3}, {@code -20261229}, {@code -20261229-14} ou {@code -1798560000}, com ou sem compressão. */
    private static final Pattern SUFIXO = Pattern.compile(
            "(?:\\.(\\d{1,9})|-(\\d{8,10}(?:-?\\d{2,6})?))(\\.gz|\\.xz|\\.bz2|\\.zst|\\.lz4)?");

    /** Um arquivo com pelo menos uma linha para enviar. */
    static final class Arquivo {
        private final Path caminho;
        private final String identidade;
        private final boolean compactado;
        private final boolean encerrado;

        private Arquivo(Path caminho, String identidade, boolean compactado, boolean encerrado) {
            this.caminho = caminho;
            this.identidade = identidade;
            this.compactado = compactado;
            this.encerrado = encerrado;
        }

        Path caminho() {
            return caminho;
        }

        /** @return SHA-256 da primeira linha */
        String identidade() {
            return identidade;
        }

        boolean compactado() {
            return compactado;
        }

        /** @return se nada mais será escrito nele, porque um arquivo mais novo já tem uma linha */
        boolean encerrado() {
            return encerrado;
        }

        /**
         * @return nulo se o conteúdo acabar antes da posição
         * @throws RotacaoException se o nome já for de outro arquivo
         */
        LeitorDeLinhas ler(long posicao) throws IOException {
            ArquivoAberto aberto = ArquivoAberto.abrir(caminho);
            LeitorDeLinhas leitor = null;
            try {
                if (!identidade.equals(aberto.identidade(encerrado))) {
                    throw new RotacaoException(caminho);
                }
                leitor = aberto.ler(posicao, encerrado);
                return leitor;
            } finally {
                if (leitor == null) {
                    aberto.close();
                }
            }
        }
    }

    /** Houve uma rotação entre a escolha do arquivo e a abertura. */
    static final class RotacaoException extends IOException {
        private static final long serialVersionUID = 1L;

        RotacaoException(Path caminho) {
            super("O arquivo " + caminho + " foi trocado por outro");
        }
    }

    /** Um arquivo rotacionado, pelo nome. */
    private static final class Rotacionado {
        private final Path caminho;
        private final int numero;
        private final String data;
        private final String compressao;

        private Rotacionado(Path caminho, Matcher sufixo) {
            this.caminho = caminho;
            this.numero = sufixo.group(1) == null ? 0 : Integer.parseInt(sufixo.group(1));
            this.data = sufixo.group(2) == null ? null : sufixo.group(2).replace("-", "");
            this.compressao = sufixo.group(3);
        }

        private boolean legivel() {
            return compressao == null || ".gz".equals(compressao);
        }
    }

    private final Path atual;
    private final Path outraPasta;
    private final Relato relato;

    /** @param outraPasta onde também procurar os rotacionados, ou nulo */
    ArquivosDoLog(Path atual, Path outraPasta, Relato relato) {
        this.atual = atual;
        this.outraPasta = outraPasta;
        this.relato = relato;
    }

    /** @return o atual, se ele tiver essa identidade; senão, nulo. Evita abrir todos os outros a cada execução */
    Arquivo atualSeFor(String identidade) throws IOException {
        try (ArquivoAberto aberto = ArquivoAberto.abrir(atual)) {
            return identidade.equals(aberto.identidade(false))
                    ? new Arquivo(atual, identidade, aberto.compactado(), false) : null;
        } catch (NoSuchFileException e) {
            return null;
        }
    }

    /**
     * A identidade é lida do mais novo para o mais antigo. Se um arquivo já tem uma linha, o programa que grava o log
     * já largou o anterior, e o que for lido dele depois disto está completo.
     *
     * @throws NoSuchFileException se um arquivo sumir durante a leitura, por causa de uma rotação
     */
    List<Arquivo> todos() throws IOException, FalhaException {
        if (!Files.isDirectory(atual.getParent())) {
            throw new FalhaException("Não achei o arquivo " + atual);
        }
        List<Path> caminhos = rotacionados().stream().map(r -> r.caminho).collect(Collectors.toList());
        if (Files.exists(atual)) {
            caminhos.add(atual);
        } else if (caminhos.isEmpty()) {
            throw new FalhaException("Não achei o arquivo " + atual);
        }
        Map<String, Arquivo> porIdentidade = new LinkedHashMap<>();
        boolean encerrado = false;
        for (int i = caminhos.size() - 1; i >= 0; i--) {
            Arquivo arquivo = identificar(caminhos.get(i), encerrado);
            if (arquivo != null) {
                Arquivo outro = porIdentidade.get(arquivo.identidade());
                if (outro == null) {
                    porIdentidade.put(arquivo.identidade(), arquivo);
                } else {
                    // Sem compressão primeiro: o .gz pode estar sendo escrito agora.
                    boolean trocar = outro.compactado() && !arquivo.compactado();
                    conferirCopia(trocar ? arquivo : outro, trocar ? outro : arquivo);
                    if (trocar) {
                        porIdentidade.put(arquivo.identidade(), arquivo);
                    }
                }
                encerrado = true;
            }
        }
        List<Arquivo> arquivos = new ArrayList<>(porIdentidade.values());
        Collections.reverse(arquivos);
        return arquivos;
    }

    private Arquivo identificar(Path caminho, boolean encerrado) throws IOException {
        try (ArquivoAberto aberto = ArquivoAberto.abrir(caminho)) {
            String identidade = aberto.identidade(encerrado);
            if (identidade == null) {
                if (aberto.compactado() && aberto.estragado()) {
                    relato.avisar("O arquivo " + caminho + " está corrompido desde o início. Nada dele foi enviado");
                }
                return null;
            }
            return new Arquivo(caminho, identidade, aberto.compactado(), encerrado);
        }
    }

    /** Dois arquivos com a mesma primeira linha são o mesmo log, com e sem compressão. */
    private void conferirCopia(Arquivo escolhido, Arquivo outro) throws IOException {
        if (tamanho(escolhido) != tamanho(outro)) {
            relato.avisar("Os arquivos " + escolhido.caminho() + " e " + outro.caminho() + " começam com a mesma linha,"
                    + " mas têm tamanhos diferentes. Só " + escolhido.caminho() + " é considerado");
        }
    }

    private static long tamanho(Arquivo arquivo) throws IOException {
        try (ArquivoAberto aberto = ArquivoAberto.abrir(arquivo.caminho())) {
            return aberto.tamanho();
        }
    }

    /** Do mais antigo para o mais novo, pelo número ou pela data do nome. A data de modificação muda em uma cópia. */
    private List<Rotacionado> rotacionados() throws IOException, FalhaException {
        List<Rotacionado> encontrados = new ArrayList<>(rotacionadosEm(atual.getParent()));
        if (outraPasta != null) {
            if (!Files.isDirectory(outraPasta)) {
                throw new FalhaException("Não achei a pasta do campo rotacionados: " + outraPasta);
            }
            if (!Files.isSameFile(outraPasta, atual.getParent())) {
                encontrados.addAll(rotacionadosEm(outraPasta));
            }
        } else {
            avisarDoArmbian();
        }
        String ilegiveis = encontrados.stream().filter(r -> !r.legivel()).map(r -> r.caminho.toString()).sorted()
                .collect(Collectors.joining(", "));
        if (!ilegiveis.isEmpty()) {
            relato.avisar("Só leio arquivos sem compressão ou em .gz. Ficaram de fora: " + ilegiveis);
        }
        encontrados.removeIf(r -> !r.legivel());
        if (encontrados.stream().anyMatch(r -> r.data == null) && encontrados.stream().anyMatch(r -> r.data != null)) {
            relato.avisar("Há arquivos rotacionados com número e com data no nome. Os com número foram considerados os"
                    + " mais antigos");
        }
        encontrados.sort(Comparator.<Rotacionado, String>comparing(r -> r.data == null ? "" : r.data)
                .thenComparing(r -> -r.numero).thenComparing(r -> r.caminho));
        return encontrados;
    }

    /** O Armbian deixa /var/log na memória e faz a rotação em /var/log.hdd. */
    private void avisarDoArmbian() throws IOException {
        Path pasta = atual.resolveSibling("").toAbsolutePath().normalize();
        Path noDisco = pasta.resolveSibling(pasta.getFileName() + ".hdd");
        if (Files.isDirectory(noDisco) && !rotacionadosEm(noDisco).isEmpty()) {
            relato.avisar("Há arquivos rotacionados em " + noDisco + ", que não estão sendo enviados. Acrescente à"
                    + " configuração: rotacionados=" + noDisco);
        }
    }

    private List<Rotacionado> rotacionadosEm(Path pasta) throws IOException {
        String nome = atual.getFileName().toString();
        List<Rotacionado> encontrados = new ArrayList<>();
        try (Stream<Path> vizinhos = Files.list(pasta)) {
            for (Path vizinho : vizinhos.collect(Collectors.toList())) {
                String outro = vizinho.getFileName().toString();
                Matcher sufixo = SUFIXO.matcher(outro.startsWith(nome) ? outro.substring(nome.length()) : "");
                if (sufixo.matches() && Files.isRegularFile(vizinho)) {
                    encontrados.add(new Rotacionado(vizinho, sufixo));
                }
            }
        }
        return encontrados;
    }
}
