package logspec.regras;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Optional;
import logspec.motor.ConjuntoRegrasCompilado;
import logspec.motor.modelo.ConjuntoRegras;
import logspec.motor.validacao.Problema;
import logspec.motor.validacao.ValidadorRegras;

/**
 * Validação completa: JSON, schema e as validações extras. Cada etapa só roda se a anterior não achou erros, porque
 * depende do que ela garante.
 */
public class ValidacaoRegras {

    private final LeitorRegras leitor = new LeitorRegras();
    private final ValidadorSchema schema = new ValidadorSchema();

    /** @param conjunto nulo se houver erros; avisos não contam */
    public record Resultado(ConjuntoRegras conjunto, List<Problema> problemas) {

        public boolean valido() {
            return conjunto != null;
        }
    }

    public Resultado validar(String json) {
        ConjuntoRegras conjunto;
        try {
            JsonNode arvore = leitor.lerArvore(json);
            Optional<String> nulo = CaractereNulo.procurar(arvore);
            if (nulo.isPresent()) {
                throw new RegrasIlegiveisException(nulo.get(), "O texto não pode ter o caractere nulo", null);
            }
            List<Problema> doSchema = schema.validar(arvore);
            if (!doSchema.isEmpty()) {
                return new Resultado(null, doSchema);
            }
            conjunto = leitor.ler(json);
        } catch (RegrasIlegiveisException e) {
            return new Resultado(null,
                    List.of(new Problema(e.caminho(), Problema.Codigo.JSON_INVALIDO, e.getMessage())));
        }
        List<Problema> problemas = ValidadorRegras.validar(conjunto);
        return new Resultado(problemas.stream().allMatch(Problema::aviso) ? conjunto : null, problemas);
    }

    /** Para regras já salvas: a validação pode ter ficado mais rígida desde então. */
    public ConjuntoRegrasCompilado compilar(String json) {
        Resultado resultado = validar(json);
        if (!resultado.valido()) {
            throw new RegrasRecusadasException(resultado.problemas().getFirst().caminho() + ": "
                    + resultado.problemas().getFirst().mensagem());
        }
        return ConjuntoRegrasCompilado.compilar(resultado.conjunto());
    }
}
