package logspec.analise;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import logspec.erros.ErroApi;
import logspec.motor.modelo.Severidade;
import logspec.regras.VersaoSalva;
import logspec.relatorio.RelatorioCompacto;
import logspec.relatorio.RelatorioCompacto.Totais;
import logspec.relatorio.RelatorioDescritivo;
import org.jboss.logging.Logger;

/** Cria, consulta, reprocessa e exclui análises. */
@ApplicationScoped
public class Analises {

    private static final Logger LOG = Logger.getLogger(Analises.class);
    private static final int MAXIMO_NOME = 255;

    private final EntityManager banco;
    private final ArmazemArquivos armazem;
    private final FilaAnalises fila;
    private final ObjectMapper json;

    Analises(EntityManager banco, ArmazemArquivos armazem, FilaAnalises fila, ObjectMapper json) {
        this.banco = banco;
        this.armazem = armazem;
        this.fila = fila;
        this.json = json;
    }

    /**
     * @param erro só quando a situação é {@code FALHOU}
     * @param totais nulo enquanto a análise não terminar, como {@code porSeveridade}
     * @param relatorioDescritivo só na consulta de uma análise, e se já foi gerado
     */
    public record Analise(
            UUID id,
            Situacao situacao,
            String erro,
            LocalDate dataReferencia,
            VersaoUsada regras,
            List<Arquivo> arquivos,
            LocalDateTime inicioLog,
            LocalDateTime fimLog,
            Instant criadaEm,
            Instant concluidaEm,
            Totais totais,
            Map<Severidade, Long> porSeveridade,
            RelatorioDescritivo relatorioDescritivo) {
    }

    /** @param regras o JSON das regras usadas na análise */
    public record ParaRelatar(RelatorioCompacto relatorio, String regras) {
    }

    /** @param id da versão, para reprocessar com as mesmas regras */
    public record VersaoUsada(UUID id, UUID conjuntoId, String conjunto, int numero) {
    }

    public record Arquivo(int ordem, String nome, String sha256, long tamanho) {
    }

    /** @param conteudo arquivo temporário, que passa para o armazém */
    public record Enviado(String nome, Path conteudo) {
    }

    private record Resumo(Totais totais, Map<Severidade, Long> porSeveridade) {
        static final Resumo NENHUM = new Resumo(null, null);
    }

    /** @param arquivos do mais antigo para o mais novo */
    public UUID enviar(List<Enviado> arquivos, UUID versao, LocalDate dataReferencia) throws IOException {
        // Antes de conferir centenas de megabytes.
        QuarkusTransaction.requiringNew().run(() -> exigirVersao(versao));
        List<ArquivoSalvo> guardados = new ArrayList<>();
        try {
            for (Enviado enviado : arquivos) {
                String nome = rotulo(enviado.nome());
                guardados.add(arquivo(armazem.guardar(enviado.conteudo(), nome), nome));
            }
            return enfileirar(() -> nova(guardados, exigirVersao(versao), dataReferencia));
        } catch (IOException | RuntimeException e) {
            guardados.forEach(a -> apagar(a.caminho));
            throw e;
        }
    }

    /** @param dataReferencia nula para usar a mesma */
    UUID reprocessar(UUID id, UUID versao, LocalDate dataReferencia) {
        return enfileirar(() -> {
            // A trava impede que uma exclusão simultânea apague os arquivos.
            AnaliseSalva original = exigir(banco.find(AnaliseSalva.class, id, LockModeType.PESSIMISTIC_WRITE));
            List<ArquivoSalvo> mesmos = original.arquivos.stream()
                    .map(a -> arquivo(new ArmazemArquivos.Guardado(a.caminho, a.sha256, a.tamanho), a.nome)).toList();
            return nova(mesmos, exigirVersao(versao), dataReferencia == null ? original.dataReferencia : dataReferencia);
        });
    }

    /** Os arquivos só saem do disco com a última análise que os usa. */
    void excluir(UUID id) {
        List<String> caminhos = QuarkusTransaction.requiringNew().call(() -> {
            AnaliseSalva analise = exigir(banco.find(AnaliseSalva.class, id, LockModeType.PESSIMISTIC_WRITE));
            if (analise.situacao == Situacao.PROCESSANDO) {
                throw ErroApi.conflito("A análise está em processamento. Espere terminar para excluir");
            }
            List<String> usados = analise.arquivos.stream().map(a -> a.caminho).toList();
            // As tabelas dependentes têm "on delete cascade".
            banco.createNativeQuery("delete from analise where id = ?1").setParameter(1, id).executeUpdate();
            return usados;
        });
        // Depois de confirmar: se a exclusão fosse desfeita, a análise ficaria sem os arquivos.
        List<String> emUso = QuarkusTransaction.requiringNew().call(() -> banco
                .createQuery("select caminho from ArquivoSalvo where caminho in ?1", String.class)
                .setParameter(1, caminhos).getResultList());
        caminhos.stream().filter(c -> !emUso.contains(c)).forEach(this::apagar);
    }

    List<Analise> listar() {
        return QuarkusTransaction.requiringNew().call(() -> {
            Map<UUID, Resumo> resumos = resumos("true", Map.of());
            return banco.createQuery("""
                    select distinct a from AnaliseSalva a join fetch a.versao v join fetch v.conjunto
                    left join fetch a.arquivos order by a.criadaEm desc, a.id""", AnaliseSalva.class)
                    .getResultStream().map(a -> completa(a, resumos.getOrDefault(a.id, Resumo.NENHUM), null)).toList();
        });
    }

    public Analise obter(UUID id) {
        return QuarkusTransaction.requiringNew().call(() -> completa(exigir(banco.find(AnaliseSalva.class, id)),
                resumos("id = :id", Map.of("id", id)).getOrDefault(id, Resumo.NENHUM), descritivo(id)));
    }

    public ParaRelatar paraRelatar(UUID id) {
        return QuarkusTransaction.requiringNew().call(() -> {
            String regras = exigirConcluida(id).versao.regras;
            String relatorio = (String) banco
                    .createNativeQuery("select cast(relatorio as text) from analise where id = ?1")
                    .setParameter(1, id).getSingleResult();
            return new ParaRelatar(ler(relatorio, new TypeReference<>() { }), regras);
        });
    }

    /** Fica no lugar do anterior. */
    public void gravarDescritivo(UUID id, RelatorioDescritivo descritivo) {
        int gravadas = QuarkusTransaction.requiringNew().call(() -> banco.createNativeQuery("""
                update analise set relatorio_descritivo = ?1, relatorio_descritivo_modelo = ?2,
                  relatorio_descritivo_cortado = ?3, relatorio_descritivo_em = ?4
                where id = ?5""")
                .setParameter(1, descritivo.texto()).setParameter(2, descritivo.modelo())
                .setParameter(3, descritivo.cortado()).setParameter(4, descritivo.geradoEm())
                .setParameter(5, id).executeUpdate());
        if (gravadas == 0) {
            throw ErroApi.naoEncontrado("A análise foi excluída enquanto o modelo escrevia");
        }
    }

    private RelatorioDescritivo descritivo(UUID id) {
        @SuppressWarnings("unchecked")
        List<Object[]> linhas = banco.createNativeQuery("""
                select relatorio_descritivo, relatorio_descritivo_modelo, relatorio_descritivo_cortado,
                  relatorio_descritivo_em
                from analise where id = ?1 and relatorio_descritivo is not null""")
                .setParameter(1, id).getResultList();
        return linhas.stream()
                .map(c -> new RelatorioDescritivo((String) c[0], (String) c[1], (Boolean) c[2], (Instant) c[3]))
                .findFirst().orElse(null);
    }

    /** Para as consultas de resultado, que não podem mostrar uma análise pela metade como se fosse vazia. */
    public AnaliseSalva exigirConcluida(UUID id) {
        AnaliseSalva analise = exigir(banco.find(AnaliseSalva.class, id));
        if (analise.situacao != Situacao.CONCLUIDA) {
            throw ErroApi.conflito("A análise não está concluída: situação " + analise.situacao);
        }
        return analise;
    }

    private UUID enfileirar(Callable<AnaliseSalva> criar) {
        UUID id = QuarkusTransaction.requiringNew().call(() -> {
            AnaliseSalva analise = criar.call();
            banco.persist(analise);
            return analise.id;
        });
        fila.acordar();
        return id;
    }

    private static AnaliseSalva nova(List<ArquivoSalvo> arquivos, VersaoSalva versao, LocalDate dataReferencia) {
        AnaliseSalva analise = new AnaliseSalva();
        analise.id = UUID.randomUUID();
        analise.versao = versao;
        analise.situacao = Situacao.NA_FILA;
        analise.dataReferencia = dataReferencia;
        analise.criadaEm = Instant.now();
        for (ArquivoSalvo arquivo : arquivos) {
            arquivo.analise = analise;
            arquivo.ordem = analise.arquivos.size();
            analise.arquivos.add(arquivo);
        }
        return analise;
    }

    private static ArquivoSalvo arquivo(ArmazemArquivos.Guardado guardado, String nome) {
        ArquivoSalvo arquivo = new ArquivoSalvo();
        arquivo.id = UUID.randomUUID();
        arquivo.nome = nome;
        arquivo.sha256 = guardado.sha256();
        arquivo.tamanho = guardado.tamanho();
        arquivo.caminho = guardado.caminho();
        return arquivo;
    }

    private static String rotulo(String nome) {
        String limpo = nome == null || nome.isBlank() ? "sem nome" : nome.replace('\0', '\uFFFD');
        return limpo.length() > MAXIMO_NOME ? limpo.substring(0, MAXIMO_NOME) : limpo;
    }

    private void apagar(String caminho) {
        try {
            armazem.apagar(caminho);
        } catch (IOException e) {
            LOG.errorf(e, "Não foi possível apagar o arquivo %s", caminho);
        }
    }

    private VersaoSalva exigirVersao(UUID id) {
        VersaoSalva versao = banco.find(VersaoSalva.class, id);
        if (versao == null) {
            throw ErroApi.pedidoInvalido("Versão de regras não encontrada: " + id);
        }
        return versao;
    }

    private static AnaliseSalva exigir(AnaliseSalva analise) {
        if (analise == null) {
            throw ErroApi.naoEncontrado("Análise não encontrada");
        }
        return analise;
    }

    /** @param condicao texto fixo do código, nunca do pedido */
    private Map<UUID, Resumo> resumos(String condicao, Map<String, Object> parametros) {
        var consulta = banco.createNativeQuery("""
                select id, cast(relatorio->'totais' as text), cast(relatorio->'porSeveridade' as text)
                from analise where relatorio is not null and\s""" + condicao);
        parametros.forEach(consulta::setParameter);
        Map<UUID, Resumo> resumos = new HashMap<>();
        @SuppressWarnings("unchecked")
        List<Object[]> linhas = consulta.getResultList();
        for (Object[] linha : linhas) {
            resumos.put((UUID) linha[0], new Resumo(ler((String) linha[1], new TypeReference<>() { }),
                    ler((String) linha[2], new TypeReference<>() { })));
        }
        return resumos;
    }

    private <T> T ler(String texto, TypeReference<T> tipo) {
        try {
            return json.readValue(texto, tipo);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Relatório ilegível no banco", e);
        }
    }

    private static Analise completa(AnaliseSalva a, Resumo resumo, RelatorioDescritivo descritivo) {
        return new Analise(a.id, a.situacao, a.erro, a.dataReferencia,
                new VersaoUsada(a.versao.id, a.versao.conjunto.id, a.versao.conjunto.nome, a.versao.numero),
                a.arquivos.stream().map(f -> new Arquivo(f.ordem, f.nome, f.sha256, f.tamanho)).toList(),
                a.inicioLog, a.fimLog, a.criadaEm, a.concluidaEm, resumo.totais(), resumo.porSeveridade(),
                descritivo);
    }
}
