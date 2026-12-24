import { ProblemaDeRegra } from '../../../api/models';
import { TipoItem, TIPOS } from '../modelo';

/** Problema em um item. O caminho é o de dentro dele: `padrao[1].nome`. */
export interface ProblemaDoItem {
  caminho: string;
  mensagem: string;
  aviso: boolean;
}

/** De `regras[2].padrao[1].nome` para o tipo, a posição e o resto. Indefinido se não aponta para um item. */
export function localizar(
  caminho: string,
): { tipo: TipoItem; indice: number; resto: string } | undefined {
  const partes = /^(\w+)\[(\d+)\]\.?(.*)$/s.exec(caminho);
  const tipo = TIPOS.find((t) => t === partes?.[1]);
  return partes && tipo ? { tipo, indice: Number(partes[2]), resto: partes[3] } : undefined;
}

/** O bloco mais específico que contém o caminho, e o que sobra do caminho dentro dele. */
export function blocoDoCaminho(
  lugares: ReadonlyMap<string, string>,
  caminho: string,
): { bloco: string; campo: string } | undefined {
  let melhor: { bloco: string; lugar: string } | undefined;
  for (const [bloco, lugar] of lugares) {
    const contem = !lugar || caminho === lugar || /^[.[]/.test(caminho.slice(lugar.length));
    if (contem && caminho.startsWith(lugar) && (!melhor || lugar.length > melhor.lugar.length)) {
      melhor = { bloco, lugar };
    }
  }
  return (
    melhor && {
      bloco: melhor.bloco,
      campo: caminho.slice(melhor.lugar.length).replace(/^\./, ''),
    }
  );
}

const CAMPOS: Record<string, string> = {
  id: 'Id',
  nome: 'Nome',
  categoria: 'Categoria',
  processos: 'Processos',
  quando: 'Quando',
  padrao: 'Padrão',
  relatorio: 'No relatório',
  texto: 'Texto',
  mascara: 'Máscara',
  valores: 'Opções',
  itens: 'Opcional',
  campo: 'Variável',
  frase: 'Frase',
  campoNivel: 'Variável do nível',
  niveis: 'Níveis',
  continuacao: 'Continua com',
  inicio: 'Começa com',
  fim: 'Termina com',
  maxLinhas: 'Máximo de linhas',
  intervaloMaxSegundos: 'Segundos entre as linhas',
  regra: 'Regra',
  chave: 'Séries',
  intervaloSegundos: 'Intervalo',
  toleranciaSegundos: 'Tolerância',
  janelaSegundos: 'Janela',
  minimo: 'Mínimo de vezes',
};

/** A mensagem com o nome do campo, já que um bloco pode ter vários. */
export function explicar(campo: string, mensagem: string): string {
  const chave = /^\w+/.exec(campo)?.[0] ?? '';
  const nome = Object.hasOwn(CAMPOS, chave) ? CAMPOS[chave] : undefined;
  return nome ? `${nome}: ${mensagem}` : mensagem;
}

export type Validacao =
  | { erro: unknown }
  | {
      /** Problemas do conjunto inteiro, sem um item. */
      gerais: ProblemaDeRegra[];
      /** Por chave do item. */
      porItem: ReadonlyMap<number, ProblemaDoItem[]>;
      erros: number;
    };

/** @param chaves chave de cada item no momento em que as regras foram enviadas, na ordem do JSON */
export function distribuir(
  problemas: readonly ProblemaDeRegra[],
  chaves: Record<TipoItem, readonly number[]>,
): Validacao {
  const gerais: ProblemaDeRegra[] = [];
  const porItem = new Map<number, ProblemaDoItem[]>();
  for (const problema of problemas) {
    const local = localizar(problema.caminho);
    const chave = local && chaves[local.tipo][local.indice];
    if (local && chave !== undefined) {
      const { mensagem, aviso } = problema;
      porItem.set(chave, [
        ...(porItem.get(chave) ?? []),
        { caminho: local.resto, mensagem, aviso },
      ]);
    } else {
      gerais.push(problema);
    }
  }
  return { gerais, porItem, erros: problemas.filter((p) => !p.aviso).length };
}
