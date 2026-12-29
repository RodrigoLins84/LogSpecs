package logspec.enviador;

import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import logspec.enviador.ArquivosDoLog.Arquivo;

/** Uma execução: descobre onde o envio parou e manda o que falta, arquivo por arquivo. */
final class Envio {

    /** Seguidos, sem nenhuma página gravada no meio. Mais que isso não é uma coincidência. */
    private static final int MAXIMO_RECOMECOS = 5;

    private final ArquivosDoLog arquivos;
    private final Estado estado;
    private final ClienteDoServidor servidor;
    private final Remessa remessa;
    private final Relato relato;

    /** Nulo se o servidor ainda não tem nada. */
    private Marcador marcador;
    /** Identidade do último arquivo lido até o fim nesta execução, ou nulo. */
    private String terminado;

    Envio(ArquivosDoLog arquivos, Estado estado, ClienteDoServidor servidor, Relato relato) {
        this.arquivos = arquivos;
        this.estado = estado;
        this.servidor = servidor;
        this.remessa = new Remessa(servidor, estado, relato);
        this.relato = relato;
    }

    /** De onde ler. */
    private static final class Ponto {
        private final Arquivo arquivo;
        private final long posicao;
        private final LocalDateTime dataReferencia;

        private Ponto(Arquivo arquivo, long posicao, LocalDateTime dataReferencia) {
            this.arquivo = arquivo;
            this.posicao = posicao;
            this.dataReferencia = dataReferencia;
        }
    }

    void executar() throws IOException, FalhaException {
        marcador = estado.ler();
        if (marcador == null) {
            marcador = servidor.marcador();
            if (marcador != null) {
                estado.gravar(marcador);
            }
        }
        int recomecos = 0;
        boolean continuar = true;
        while (continuar) {
            Marcador marcadorAntes = marcador;
            String terminadoAntes = terminado;
            IOException rotacao = null;
            try {
                Ponto ponto = proximo();
                continuar = ponto != null && enviar(ponto);
            } catch (NoSuchFileException | ArquivosDoLog.RotacaoException e) {
                // O logrotate rodou agora: procura os arquivos de novo.
                rotacao = e;
            }
            boolean avancou = !Objects.equals(marcador, marcadorAntes) || !Objects.equals(terminado, terminadoAntes);
            recomecos = avancou ? 0 : recomecos + 1;
            if (recomecos > MAXIMO_RECOMECOS) {
                throw rotacao != null ? new FalhaException("Os arquivos do log não param de mudar: " + rotacao, rotacao)
                        : new FalhaException("O servidor recusa o ponto de retomada que ele mesmo informou: " + marcador);
            }
        }
    }

    /** @return se pode haver mais o que enviar */
    private boolean enviar(Ponto ponto) throws IOException, FalhaException {
        Arquivo arquivo = ponto.arquivo;
        try (LeitorDeLinhas leitor = arquivo.ler(ponto.posicao)) {
            if (leitor == null) {
                relato.avisar("O arquivo " + arquivo.caminho() + " acaba antes de onde o envio parou, no byte "
                        + ponto.posicao + ". Pode haver um buraco no log");
            } else {
                Remessa.Resultado resultado = remessa.enviar(leitor, arquivo.identidade(), marcador,
                        ponto.dataReferencia);
                marcador = resultado.marcador();
                if (!resultado.completo()) {
                    terminado = null;
                    return true;
                }
                if (leitor.estrago() != null) {
                    relato.avisar("O arquivo " + arquivo.caminho() + " está corrompido. Foi enviado até onde deu para"
                            + " ler, e o resto dele se perdeu");
                }
            }
        }
        terminado = arquivo.identidade();
        return arquivo.encerrado();
    }

    /** @return nulo se não houver mais nada */
    private Ponto proximo() throws IOException, FalhaException {
        if (marcador != null && terminado == null) {
            Arquivo atual = arquivos.atualSeFor(marcador.arquivo());
            if (atual != null) {
                return new Ponto(atual, marcador.posicao(), null);
            }
        }
        List<Arquivo> todos = arquivos.todos();
        if (terminado != null) {
            int indice = indice(todos, terminado);
            if (indice >= 0) {
                return indice + 1 == todos.size() ? null : doInicio(todos, indice + 1);
            }
        }
        if (todos.isEmpty()) {
            return null;
        }
        if (marcador == null) {
            return doInicio(todos, 0);
        }
        int indice = indice(todos, marcador.arquivo());
        return indice >= 0 ? new Ponto(todos.get(indice), marcador.posicao(), null) : pelaData(todos);
    }

    private Ponto doInicio(List<Arquivo> todos, int indice) throws IOException {
        return new Ponto(todos.get(indice), 0, marcador == null ? dataReferencia(todos) : null);
    }

    private static int indice(List<Arquivo> todos, String identidade) {
        for (int i = 0; i < todos.size(); i++) {
            if (todos.get(i).identidade().equals(identidade)) {
                return i;
            }
        }
        return -1;
    }

    /** O arquivo do marcador não existe mais. Repetir linhas do mesmo segundo é melhor que perdê-las. */
    private Ponto pelaData(List<Arquivo> todos) throws IOException {
        Datador datador = new Datador(dataReferencia(todos));
        long puladas = 0;
        for (Arquivo arquivo : todos) {
            try (LeitorDeLinhas leitor = arquivo.ler(0)) {
                long posicao = 0;
                for (Linha linha = leitor.proxima(); linha != null; linha = leitor.proxima()) {
                    if (!datador.datar(linha.texto()).isBefore(marcador.data())) {
                        avisarBuraco(puladas);
                        return new Ponto(arquivo, posicao, null);
                    }
                    posicao = linha.fim();
                    puladas++;
                }
            }
        }
        avisarBuraco(puladas);
        return null;
    }

    private void avisarBuraco(long puladas) {
        relato.avisar("Não achei o arquivo em que o envio parou, em " + marcador.dataUltimaLinha()
                + ". Pode haver um buraco no log. Linhas anteriores a essa data, puladas: " + puladas);
    }

    private static LocalDateTime dataReferencia(List<Arquivo> todos) throws IOException {
        DataDeReferencia referencia = new DataDeReferencia();
        boolean continuar = true;
        for (int i = 0; i < todos.size() && continuar; i++) {
            try (LeitorDeLinhas leitor = todos.get(i).ler(0)) {
                for (Linha linha = leitor.proxima(); linha != null && continuar; linha = leitor.proxima()) {
                    continuar = referencia.observar(linha.texto());
                }
            }
        }
        return referencia.concluir(LocalDateTime.now());
    }
}
