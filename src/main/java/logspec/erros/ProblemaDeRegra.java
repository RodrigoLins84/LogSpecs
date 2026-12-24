package logspec.erros;

import logspec.motor.validacao.Problema;

/**
 * Problema de validação, como sai na API.
 *
 * @param caminho por exemplo {@code regras[2].padrao[1].nome}; vazio quando é o documento inteiro
 * @param aviso verdadeiro se não impede salvar
 */
public record ProblemaDeRegra(String caminho, Problema.Codigo codigo, String mensagem, boolean aviso) {

    public static ProblemaDeRegra de(Problema p) {
        return new ProblemaDeRegra(p.caminho(), p.codigo(), p.mensagem(), p.aviso());
    }
}
