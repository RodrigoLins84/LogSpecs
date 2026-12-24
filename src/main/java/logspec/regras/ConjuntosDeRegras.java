package logspec.regras;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.transaction.Transactional;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import logspec.erros.ErroApi;
import logspec.erros.ProblemaDeRegra;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.hibernate.exception.ConstraintViolationException;

/** Guarda conjuntos de regras. Salvar cria sempre uma versão nova. */
@ApplicationScoped
public class ConjuntosDeRegras {

    private final EntityManager banco;
    private final ObjectMapper json;
    private final ValidacaoRegras validacao = new ValidacaoRegras();

    ConjuntosDeRegras(EntityManager banco, ObjectMapper json) {
        this.banco = banco;
        this.json = json;
    }

    public record Conjunto(UUID id, String nome, Instant criadoEm, ResumoVersao versaoAtual) {
    }

    public record ResumoVersao(UUID id, int numero, String comentario, Instant criadoEm) {

        static ResumoVersao de(VersaoSalva v) {
            return new ResumoVersao(v.id, v.numero, v.comentario, v.criadoEm);
        }
    }

    /**
     * @param regras no formato de {@code contracts/regras.schema.json}
     * @param avisos da validação; só na resposta de quem salva
     */
    public record Versao(
            UUID id,
            UUID conjuntoId,
            int numero,
            String comentario,
            Instant criadoEm,
            @Schema(implementation = Object.class) JsonNode regras,
            @Schema(implementation = Object.class) JsonNode layout,
            List<ProblemaDeRegra> avisos) {
    }

    /** Conteúdo de uma versão nova. */
    record Conteudo(JsonNode regras, JsonNode layout, String comentario) {
    }

    @Transactional
    public List<Conjunto> listar() {
        return banco.createQuery("""
                from VersaoSalva v join fetch v.conjunto c
                where v.numero = (select max(o.numero) from VersaoSalva o where o.conjunto = c)
                order by lower(c.nome), c.id""", VersaoSalva.class)
                .getResultStream()
                .map(v -> new Conjunto(v.conjunto.id, v.conjunto.nome, v.conjunto.criadoEm, ResumoVersao.de(v)))
                .toList();
    }

    @Transactional
    public boolean vazio() {
        return banco.createQuery("select count(*) from ConjuntoSalvo", Long.class).getSingleResult() == 0;
    }

    @Transactional
    public List<ResumoVersao> versoes(UUID conjunto) {
        exigir(banco.find(ConjuntoSalvo.class, conjunto));
        return banco.createQuery("from VersaoSalva where conjunto.id = ?1 order by numero desc", VersaoSalva.class)
                .setParameter(1, conjunto).getResultStream().map(ResumoVersao::de).toList();
    }

    @Transactional
    public Versao versao(UUID conjunto, int numero) {
        return banco.createQuery("from VersaoSalva where conjunto.id = ?1 and numero = ?2", VersaoSalva.class)
                .setParameter(1, conjunto).setParameter(2, numero).getResultStream().findFirst()
                .map(v -> completa(v, null))
                .orElseThrow(() -> ErroApi.naoEncontrado("Versão não encontrada"));
    }

    @Transactional
    Versao criar(Conteudo conteudo) {
        ValidacaoRegras.Resultado validadas = validar(conteudo);
        ConjuntoSalvo conjunto = new ConjuntoSalvo();
        conjunto.id = UUID.randomUUID();
        conjunto.nome = validadas.conjunto().nome();
        conjunto.criadoEm = Instant.now();
        banco.persist(conjunto);
        return gravar(conjunto, 1, conteudo, validadas);
    }

    /** Quem salva a partir de uma versão que já não é a atual recebe um conflito, em vez de apagar o que veio depois. */
    @Transactional
    Versao salvar(UUID id, int versaoBase, Conteudo conteudo) {
        ValidacaoRegras.Resultado validadas = validar(conteudo);
        // A trava faz a segunda de duas gravações simultâneas esperar e enxergar a versão da primeira.
        ConjuntoSalvo conjunto = exigir(banco.find(ConjuntoSalvo.class, id, LockModeType.PESSIMISTIC_WRITE));
        int atual = banco.createQuery("select max(numero) from VersaoSalva where conjunto = ?1", Integer.class)
                .setParameter(1, conjunto).getSingleResult();
        if (versaoBase != atual) {
            throw ErroApi.conflito("As regras mudaram: a versão atual é a " + atual
                    + ", e esta edição partiu da " + versaoBase);
        }
        conjunto.nome = validadas.conjunto().nome();
        return gravar(conjunto, atual + 1, conteudo, validadas);
    }

    private Versao gravar(ConjuntoSalvo conjunto, int numero, Conteudo conteudo, ValidacaoRegras.Resultado validadas) {
        VersaoSalva versao = new VersaoSalva();
        versao.id = UUID.randomUUID();
        versao.conjunto = conjunto;
        versao.numero = numero;
        versao.regras = conteudo.regras().toString();
        versao.layout = ausente(conteudo.layout()) ? null : conteudo.layout().toString();
        versao.comentario = conteudo.comentario();
        versao.criadoEm = Instant.now();
        try {
            banco.persist(versao);
            banco.flush();
        } catch (ConstraintViolationException e) {
            throw ErroApi.conflito("Já existe um conjunto com o nome \"" + conjunto.nome + "\"");
        }
        return completa(versao, validadas.problemas().stream().map(ProblemaDeRegra::de).toList());
    }

    private ValidacaoRegras.Resultado validar(Conteudo conteudo) {
        if (ausente(conteudo.regras())) {
            throw ErroApi.pedidoInvalido("Falta o campo \"regras\"");
        }
        ValidacaoRegras.Resultado resultado = validacao.validar(conteudo.regras().toString());
        if (!resultado.valido()) {
            throw ErroApi.regrasInvalidas(resultado.problemas());
        }
        if (!ausente(conteudo.layout()) && CaractereNulo.procurar(conteudo.layout()).isPresent()
                || conteudo.comentario() != null && conteudo.comentario().indexOf('\0') >= 0) {
            throw ErroApi.pedidoInvalido("O layout e o comentário não podem ter o caractere nulo");
        }
        return resultado;
    }

    private static boolean ausente(JsonNode valor) {
        return valor == null || valor.isNull();
    }

    private Versao completa(VersaoSalva v, List<ProblemaDeRegra> avisos) {
        try {
            return new Versao(v.id, v.conjunto.id, v.numero, v.comentario, v.criadoEm, json.readTree(v.regras),
                    v.layout == null ? null : json.readTree(v.layout), avisos);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Regras ilegíveis no banco, versão " + v.id, e);
        }
    }

    private static ConjuntoSalvo exigir(ConjuntoSalvo conjunto) {
        if (conjunto == null) {
            throw ErroApi.naoEncontrado("Conjunto de regras não encontrado");
        }
        return conjunto;
    }
}
