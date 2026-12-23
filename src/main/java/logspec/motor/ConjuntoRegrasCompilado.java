package logspec.motor;

import java.util.List;
import logspec.motor.cabecalho.ReconhecedorCabecalho;
import logspec.motor.modelo.ConjuntoRegras;
import logspec.motor.regra.AplicadorRegras;
import logspec.motor.validacao.Problema;
import logspec.motor.validacao.ValidadorRegras;

/** Regras prontas para analisar um log. Só existe para conjuntos sem erros. Imutável. */
public final class ConjuntoRegrasCompilado {

    private final ConjuntoRegras conjunto;
    private final ReconhecedorCabecalho cabecalhos;
    private final AplicadorRegras regras;

    private ConjuntoRegrasCompilado(ConjuntoRegras conjunto) {
        this.conjunto = conjunto;
        this.cabecalhos = new ReconhecedorCabecalho(conjunto.cabecalhosInternos());
        this.regras = new AplicadorRegras(conjunto.regras());
    }

    /** @throws RegrasInvalidasException se a validação achar erros; avisos não impedem */
    public static ConjuntoRegrasCompilado compilar(ConjuntoRegras conjunto) {
        List<Problema> erros = ValidadorRegras.validar(conjunto).stream().filter(p -> !p.aviso()).toList();
        if (!erros.isEmpty()) {
            throw new RegrasInvalidasException(erros);
        }
        return new ConjuntoRegrasCompilado(conjunto);
    }

    public ConjuntoRegras conjunto() {
        return conjunto;
    }

    public ReconhecedorCabecalho cabecalhos() {
        return cabecalhos;
    }

    public AplicadorRegras regras() {
        return regras;
    }
}
