package logspec.continuo;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.transaction.Transactional;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import logspec.erros.ErroApi;
import logspec.regras.ConjuntoSalvo;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.hibernate.exception.ConstraintViolationException;

/** Cadastro dos tipos de log: que conjunto de regras processa os logs de cada um. */
@ApplicationScoped
public class TiposDeLog {

    private static final int MAXIMO_NOME = 80;
    private static final int MAXIMO_DESCRICAO = 500;

    private final EntityManager banco;

    TiposDeLog(EntityManager banco) {
        this.banco = banco;
    }

    public record TipoDeLog(UUID id, String nome, String descricao, ConjuntoDoTipo conjunto, Instant criadoEm) {

        static TipoDeLog de(TipoSalvo t) {
            return new TipoDeLog(t.id, t.nome, t.descricao, new ConjuntoDoTipo(t.conjunto.id, t.conjunto.nome),
                    t.criadoEm);
        }
    }

    public record ConjuntoDoTipo(UUID id, String nome) {
    }

    public record DadosDoTipo(
            @Schema(required = true, maxLength = MAXIMO_NOME) String nome,
            @Schema(maxLength = MAXIMO_DESCRICAO) String descricao,
            @Schema(required = true) UUID conjuntoId) {
    }

    @Transactional
    List<TipoDeLog> listar() {
        return banco.createQuery("from TipoSalvo t join fetch t.conjunto order by lower(t.nome), t.id",
                TipoSalvo.class).getResultStream().map(TipoDeLog::de).toList();
    }

    @Transactional
    TipoDeLog criar(DadosDoTipo dados) {
        TipoSalvo tipo = new TipoSalvo();
        tipo.id = UUID.randomUUID();
        tipo.criadoEm = Instant.now();
        preencher(tipo, dados);
        banco.persist(tipo);
        return gravar(tipo);
    }

    @Transactional
    TipoDeLog alterar(UUID id, DadosDoTipo dados) {
        TipoSalvo tipo = exigir(banco.find(TipoSalvo.class, id));
        preencher(tipo, dados);
        return gravar(tipo);
    }

    @Transactional
    void excluir(UUID id) {
        // A trava faz um log que está sendo criado com este tipo esperar, ou aparecer na consulta abaixo.
        TipoSalvo tipo = exigir(banco.find(TipoSalvo.class, id, LockModeType.PESSIMISTIC_WRITE));
        List<String> logs = logsDoTipo(id);
        if (!logs.isEmpty()) {
            throw ErroApi.conflito((logs.size() == 1 ? "Um log usa" : logs.size() + " logs usam")
                    + " este tipo: " + logs.stream().collect(Collectors.joining(", "))
                    + ". Troque o tipo deles ou exclua-os antes");
        }
        banco.remove(tipo);
    }

    private List<String> logsDoTipo(UUID tipo) {
        @SuppressWarnings("unchecked")
        List<String> logs = banco.createNativeQuery("""
                select nome || ' (' || maquina || ')' from log_maquina where tipo_id = ?1
                order by lower(nome), lower(maquina)""").setParameter(1, tipo).getResultList();
        return logs;
    }

    private void preencher(TipoSalvo tipo, DadosDoTipo dados) {
        if (dados == null) {
            throw ErroApi.pedidoInvalido("Falta o corpo do pedido");
        }
        String nome = Campos.obrigatorio("nome", "o nome do tipo", dados.nome(), MAXIMO_NOME);
        String descricao = Campos.opcional("descricao", dados.descricao(), MAXIMO_DESCRICAO);
        if (dados.conjuntoId() == null) {
            throw ErroApi.campoInvalido("conjuntoId", "Escolha o conjunto de regras");
        }
        ConjuntoSalvo conjunto = banco.find(ConjuntoSalvo.class, dados.conjuntoId());
        if (conjunto == null) {
            throw ErroApi.campoInvalido("conjuntoId", "O conjunto de regras não existe mais");
        }
        tipo.nome = nome;
        tipo.descricao = descricao;
        tipo.conjunto = conjunto;
    }

    private TipoDeLog gravar(TipoSalvo tipo) {
        try {
            banco.flush();
        } catch (ConstraintViolationException e) {
            throw ErroApi.campoRepetido("nome", "Já existe um tipo de log com o nome \"" + tipo.nome + "\"");
        }
        return TipoDeLog.de(tipo);
    }

    private static TipoSalvo exigir(TipoSalvo tipo) {
        if (tipo == null) {
            throw ErroApi.naoEncontrado("Tipo de log não encontrado");
        }
        return tipo;
    }
}
