import { Destaque } from '../../../api/models';

/** Parte de uma linha. Com `campo`, é o valor de uma variável. */
export interface Trecho {
  texto: string;
  campo?: string;
}

/**
 * Divide o texto nos destaques. As posições contam em unidades UTF-16, como o `slice`. Juntar os trechos devolve
 * sempre o texto inteiro.
 */
export function dividir(
  texto: string,
  destaques: readonly Pick<Destaque, 'campo' | 'inicio' | 'fim'>[],
): Trecho[] {
  const trechos: Trecho[] = [];
  let posicao = 0;
  for (const { campo, inicio, fim } of [...destaques].sort((a, b) => a.inicio - b.inicio)) {
    if (inicio < posicao || fim <= inicio || fim > texto.length) {
      continue;
    }
    if (inicio > posicao) {
      trechos.push({ texto: texto.slice(posicao, inicio) });
    }
    trechos.push({ texto: texto.slice(inicio, fim), campo });
    posicao = fim;
  }
  if (posicao < texto.length) {
    trechos.push({ texto: texto.slice(posicao) });
  }
  return trechos;
}
