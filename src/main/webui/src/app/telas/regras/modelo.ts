/** Formato de `contracts/regras.schema.json`. Quem confere o conteúdo é o servidor. */

import { Severidade } from '../../api/models';

export type Casar = 'tudo' | 'inicio' | 'contem';

export type Elemento =
  | { tipo: 'fixo'; texto: string }
  | { tipo: 'variavel'; nome: string; formato: string; mascara?: string }
  | { tipo: 'um_de'; valores: string[]; nome?: string }
  | { tipo: 'espaco' }
  | { tipo: 'opcional'; itens: Elemento[] };

export interface Trecho {
  casar?: Casar;
  padrao: Elemento[];
}

export interface CabecalhoInterno {
  id: string;
  processos: string[];
  padrao: Elemento[];
  campoNivel?: string;
  niveis?: Record<string, Severidade>;
}

export interface Agrupamento {
  id: string;
  processos: string[];
  modo: 'continuacao' | 'inicio_fim';
  continuacao?: Trecho[];
  inicio?: Trecho[];
  fim?: Trecho[];
  maxLinhas: number;
  intervaloMaxSegundos: number;
}

export interface Quando {
  processos?: string[];
  cabecalhoInterno?: string;
  agrupamento?: string;
}

export interface Relatorio {
  acao: 'contar' | 'listar' | 'distribuicao' | 'ignorar';
  campo?: string;
  frase?: string;
}

export interface Regra {
  id: string;
  nome: string;
  ativa?: boolean;
  categoria: string;
  severidade: Severidade | 'DO_NIVEL';
  prioridade: 'alta' | 'normal' | 'baixa';
  quando?: Quando;
  casar?: Casar;
  padrao: Elemento[];
  relatorio?: Relatorio;
}

export interface Heartbeat {
  id: string;
  nome: string;
  regra: string;
  chave?: string[];
  intervaloSegundos: number;
  toleranciaSegundos: number;
  severidade: Severidade;
}

export interface Rajada {
  id: string;
  severidadeMinima: Severidade;
  janelaSegundos: number;
  minimo: number;
}

/** Listas do conjunto de regras. O nome é o do campo no JSON. */
export interface Itens {
  cabecalhosInternos: CabecalhoInterno;
  agrupamentos: Agrupamento;
  regras: Regra;
  heartbeats: Heartbeat;
  rajadas: Rajada;
}

export type TipoItem = keyof Itens;
export type Item = Itens[TipoItem];

export type ConjuntoRegras = {
  versao: string;
  nome: string;
  descricao?: string;
} & { regras: Regra[] } & { [T in Exclude<TipoItem, 'regras'>]?: Itens[T][] };

export const TIPOS: readonly TipoItem[] = [
  'regras',
  'cabecalhosInternos',
  'agrupamentos',
  'heartbeats',
  'rajadas',
];

/** Nomes das variáveis de um padrão, na ordem e sem repetir. */
export function variaveisDoPadrao(padrao: readonly Elemento[]): string[] {
  const nomes = padrao.flatMap((e) => {
    switch (e.tipo) {
      case 'variavel':
        return [e.nome];
      case 'um_de':
        return e.nome ? [e.nome] : [];
      case 'opcional':
        return variaveisDoPadrao(e.itens);
      default:
        return [];
    }
  });
  return [...new Set(nomes.filter(Boolean))];
}

/** As do padrão e, se a regra exige um agrupamento, as dos trechos de continuação. */
export function variaveisDaRegra(regra: Regra, conjunto: ConjuntoRegras): string[] {
  const grupo = conjunto.agrupamentos?.find((a) => a.id === regra.quando?.agrupamento);
  const doGrupo = (grupo?.continuacao ?? []).flatMap((t) => variaveisDoPadrao(t.padrao));
  return [...new Set([...variaveisDoPadrao(regra.padrao), ...doGrupo])];
}
