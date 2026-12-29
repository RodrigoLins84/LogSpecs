package logspec.continuo;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.transaction.Transactional;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import logspec.erros.ErroApi;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.hibernate.exception.ConstraintViolationException;

/** Cadastro dos logs que as máquinas enviam. */
@ApplicationScoped
public class LogsDeMaquina {

    private static final int MAXIMO_NOME = 80;
    private static final int MAXIMO_MAQUINA = 253;
    private static final int MAXIMO_CAMINHO = 500;
    /** Vira nome de arquivo e parte de um comando na máquina, então não pode ter espaço nem símbolo do shell. */
    private static final Pattern NOME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]*");

    private final EntityManager banco;

    LogsDeMaquina(EntityManager banco) {
        this.banco = banco;
    }

    /** @param ultimoRecebimento falta enquanto a máquina não enviar nada */
    public record LogDeMaquina(UUID id, String nome, String maquina, String caminho, TipoDoLog tipo,
            Instant ultimoRecebimento, Instant criadoEm) {

        static LogDeMaquina de(LogSalvo l) {
            return new LogDeMaquina(l.id, l.nome, l.maquina, l.caminho, new TipoDoLog(l.tipo.id, l.tipo.nome),
                    l.ultimoRecebimento, l.criadoEm);
        }
    }

    public record TipoDoLog(UUID id, String nome) {
    }

    /** @param chave aparece só aqui, ao criar o log ou trocar a chave */
    public record LogComChave(LogDeMaquina log, String chave) {

        /** Para a chave não ir parar em um log por engano. */
        @Override
        public String toString() {
            return "LogComChave[log=" + log + ", chave=oculta]";
        }
    }

    /**
     * @param nome distingue máquinas com o mesmo nome e o mesmo arquivo
     * @param caminho do arquivo na máquina
     */
    public record DadosDoLog(
            @Schema(required = true, maxLength = MAXIMO_NOME) String nome,
            @Schema(required = true, maxLength = MAXIMO_MAQUINA) String maquina,
            @Schema(required = true, maxLength = MAXIMO_CAMINHO) String caminho,
            @Schema(required = true) UUID tipoId) {
    }

    @Transactional
    List<LogDeMaquina> listar() {
        return banco.createQuery("from LogSalvo l join fetch l.tipo order by lower(l.nome), lower(l.maquina), l.id",
                LogSalvo.class).getResultStream().map(LogDeMaquina::de).toList();
    }

    @Transactional
    LogDeMaquina obter(UUID id) {
        return LogDeMaquina.de(exigir(banco.find(LogSalvo.class, id)));
    }

    @Transactional
    LogComChave criar(DadosDoLog dados) {
        ChaveDeEnvio chave = ChaveDeEnvio.nova();
        LogSalvo log = new LogSalvo();
        log.id = UUID.randomUUID();
        log.criadoEm = Instant.now();
        log.chaveSha256 = chave.sha256();
        preencher(log, dados);
        banco.persist(log);
        return new LogComChave(gravar(log), chave.valor());
    }

    @Transactional
    LogDeMaquina alterar(UUID id, DadosDoLog dados) {
        LogSalvo log = exigir(banco.find(LogSalvo.class, id));
        preencher(log, dados);
        return gravar(log);
    }

    /** A chave antiga deixa de valer na hora. */
    @Transactional
    LogComChave trocarChave(UUID id) {
        LogSalvo log = exigir(banco.find(LogSalvo.class, id, LockModeType.PESSIMISTIC_WRITE));
        ChaveDeEnvio chave = ChaveDeEnvio.nova();
        log.chaveSha256 = chave.sha256();
        return new LogComChave(LogDeMaquina.de(log), chave.valor());
    }

    @Transactional
    void excluir(UUID id) {
        banco.remove(exigir(banco.find(LogSalvo.class, id, LockModeType.PESSIMISTIC_WRITE)));
    }

    private void preencher(LogSalvo log, DadosDoLog dados) {
        if (dados == null) {
            throw ErroApi.pedidoInvalido("Falta o corpo do pedido");
        }
        String nome = Campos.obrigatorio("nome", "o nome do log", dados.nome(), MAXIMO_NOME);
        if (!NOME.matcher(nome).matches()) {
            throw ErroApi.campoInvalido("nome", "Use só letras sem acento, números, ponto, hífen e sublinhado, "
                    + "começando por letra ou número: o nome é usado no arquivo de configuração da máquina");
        }
        String maquina = Campos.obrigatorio("maquina", "o nome da máquina", dados.maquina(), MAXIMO_MAQUINA);
        String caminho = Campos.obrigatorio("caminho", "o caminho do arquivo", dados.caminho(), MAXIMO_CAMINHO);
        if (!caminho.startsWith("/") || caminho.endsWith("/")) {
            throw ErroApi.campoInvalido("caminho", "Informe o caminho completo do arquivo, como /var/log/syslog");
        }
        if (dados.tipoId() == null) {
            throw ErroApi.campoInvalido("tipoId", "Escolha o tipo de log");
        }
        // Com a trava, o tipo não pode ser excluído antes de o log ser gravado.
        TipoSalvo tipo = banco.find(TipoSalvo.class, dados.tipoId(), LockModeType.PESSIMISTIC_READ);
        if (tipo == null) {
            throw ErroApi.campoInvalido("tipoId", "O tipo de log não existe mais");
        }
        log.nome = nome;
        log.maquina = maquina;
        log.caminho = caminho;
        log.tipo = tipo;
    }

    private LogDeMaquina gravar(LogSalvo log) {
        try {
            banco.flush();
        } catch (ConstraintViolationException e) {
            throw ErroApi.campoRepetido("nome", "A máquina \"" + log.maquina + "\" já tem um log com o nome \""
                    + log.nome + "\"");
        }
        return LogDeMaquina.de(log);
    }

    private static LogSalvo exigir(LogSalvo log) {
        if (log == null) {
            throw ErroApi.naoEncontrado("Log não encontrado");
        }
        return log;
    }
}
