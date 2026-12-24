import { computed, signal } from '@angular/core';

import { EstadoDosBlocos } from './blocos/para-blocos';
import type { ProblemaNoBloco } from './blocos/para-json';
import { ConjuntoRegras, Item, Itens, TipoItem, TIPOS } from './modelo';

export interface Posicao {
  x: number;
  y: number;
}

/** Posição do bloco raiz de cada item, por tipo e id. É o `layout` da versão, e pode ser descartado. */
export type Layout = Partial<Record<TipoItem, Record<string, Posicao>>>;

export interface ItemEditado {
  /** Identifica o item mesmo que o id mude. Nunca se repete. */
  chave: number;
  tipo: TipoItem;
  json: Item;
  posicao?: Posicao;
  /** Os blocos como ficaram, inclusive os soltos, que não têm lugar no JSON. */
  blocos?: EstadoDosBlocos;
  problemas: readonly ProblemaNoBloco[];
}

export type Alteracao = Pick<ItemEditado, 'json' | 'posicao' | 'blocos' | 'problemas'>;

type Listas = Record<TipoItem, readonly ItemEditado[]>;

let ultimaChave = 0;

/** Um conjunto de regras em edição, a partir de uma versão salva. */
export class Edicao {
  private readonly base;
  private readonly listas;

  /** Número da versão de que a edição partiu. */
  readonly numero;

  /** A versão salva de que a edição partiu. */
  readonly original;

  /** O JSON a validar e salvar. Só muda quando o conteúdo muda. */
  readonly conjunto;

  readonly mudou;

  /** @param conteudo o que será editado, se não for o da versão atual */
  constructor(numero: number, original: ConjuntoRegras, layout?: Layout, conteudo = original) {
    this.numero = signal(numero);
    this.original = signal(original);
    this.base = conteudo;
    this.listas = signal<Listas>(separar(conteudo, layout));
    this.conjunto = computed(() => juntar(this.base, this.listas()), { equal: igual });
    this.mudou = computed(
      () =>
        !igual(this.conjunto(), this.original()) ||
        TIPOS.some((t) => this.listas()[t].some((i) => i.problemas.length > 0)),
    );
  }

  itens(tipo: TipoItem): readonly ItemEditado[] {
    return this.listas()[tipo];
  }

  layout(): Layout {
    const layout: Layout = {};
    for (const tipo of TIPOS) {
      const movidos = this.itens(tipo).flatMap(({ json, posicao }) =>
        posicao ? [[json.id, posicao] as const] : [],
      );
      if (movidos.length) {
        layout[tipo] = Object.fromEntries(movidos);
      }
    }
    return layout;
  }

  criar<T extends TipoItem>(tipo: T, json: Itens[T]): ItemEditado {
    const ids = new Set(this.itens(tipo).map((i) => i.json.id));
    let id = json.id;
    for (let n = 2; ids.has(id); n++) {
      id = `${json.id}_${n}`;
    }
    const item = novo(tipo, { ...json, id });
    this.mudar(tipo, (itens) => [...itens, item]);
    return item;
  }

  alterar(item: ItemEditado, alteracao: Alteracao): void {
    this.mudar(item.tipo, (itens) =>
      itens.map((i) => {
        if (i.chave !== item.chave) {
          return i;
        }
        // Sem mudança no conteúdo, vale o JSON original.
        const json = igual(i.json, alteracao.json) ? i.json : alteracao.json;
        return { ...i, ...alteracao, json };
      }),
    );
  }

  excluir(item: ItemEditado): void {
    this.mudar(item.tipo, (itens) => itens.filter((i) => i.chave !== item.chave));
  }

  mover(item: ItemEditado, passo: -1 | 1): void {
    this.mudar(item.tipo, (itens) => {
      const de = itens.findIndex((i) => i.chave === item.chave);
      const para = de + passo;
      if (de < 0 || para < 0 || para >= itens.length) {
        return itens;
      }
      const lista = [...itens];
      [lista[de], lista[para]] = [lista[para], lista[de]];
      return lista;
    });
  }

  /** Depois de salvar. O que mudou durante a gravação continua como mudança. */
  salva(numero: number, conjunto: ConjuntoRegras): void {
    this.numero.set(numero);
    this.original.set(conjunto);
  }

  private mudar(
    tipo: TipoItem,
    funcao: (itens: readonly ItemEditado[]) => readonly ItemEditado[],
  ): void {
    this.listas.update((l) => ({ ...l, [tipo]: funcao(l[tipo]) }));
  }
}

function novo(tipo: TipoItem, json: Item, posicao?: Posicao): ItemEditado {
  return { chave: ++ultimaChave, tipo, json, posicao, problemas: [] };
}

function separar(conjunto: ConjuntoRegras, layout?: Layout): Listas {
  return Object.fromEntries(
    TIPOS.map((tipo) => [
      tipo,
      ((conjunto[tipo] ?? []) as Item[]).map((json) =>
        novo(tipo, json, posicaoValida(layout?.[tipo]?.[json.id])),
      ),
    ]),
  ) as unknown as Listas;
}

function posicaoValida(posicao: Partial<Posicao> | undefined): Posicao | undefined {
  return Number.isFinite(posicao?.x) && Number.isFinite(posicao?.y)
    ? (posicao as Posicao)
    : undefined;
}

/** Uma lista que não existia no JSON e continua vazia não aparece. */
function juntar(base: ConjuntoRegras, listas: Listas): ConjuntoRegras {
  const conjunto: Record<string, unknown> = { ...base };
  for (const tipo of TIPOS) {
    if (listas[tipo].length || tipo in base) {
      conjunto[tipo] = listas[tipo].map((i) => i.json);
    }
  }
  return conjunto as unknown as ConjuntoRegras;
}

/** Igualdade de JSON: a ordem dos campos de um objeto não importa. */
export function igual(a: unknown, b: unknown): boolean {
  if (a === b) {
    return true;
  }
  if (typeof a !== 'object' || typeof b !== 'object' || !a || !b) {
    return false;
  }
  if (Array.isArray(a) || Array.isArray(b)) {
    return (
      Array.isArray(a) &&
      Array.isArray(b) &&
      a.length === b.length &&
      a.every((v, i) => igual(v, b[i]))
    );
  }
  const [x, y] = [a as Record<string, unknown>, b as Record<string, unknown>];
  const campos = Object.keys(x);
  return (
    campos.length === Object.keys(y).length &&
    campos.every((c) => Object.hasOwn(y, c) && igual(x[c], y[c]))
  );
}
