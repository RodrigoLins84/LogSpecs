import type { serialization } from 'blockly/core';

import {
  Agrupamento,
  CabecalhoInterno,
  Elemento,
  Heartbeat,
  Item,
  Itens,
  Rajada,
  Regra,
  TipoItem,
  Trecho,
} from '../modelo';
import { listaParaTexto } from './listas';
import type { Extras } from './para-json';

type Bloco = serialization.blocks.State;

/** Estado de um espaço de trabalho, no formato de `Blockly.serialization.workspaces.load`. */
export interface EstadoDosBlocos {
  blocks: { languageVersion: 0; blocks: Bloco[] };
}

const CONVERSORES: { [T in TipoItem]: (item: Itens[T]) => Bloco } = {
  regras: regra,
  cabecalhosInternos: cabecalho,
  agrupamentos: agrupamento,
  heartbeats: heartbeat,
  rajadas: rajada,
};

export function jsonParaBlocos(
  tipo: TipoItem,
  item: Item,
  posicao: { x: number; y: number } = { x: 24, y: 24 },
): EstadoDosBlocos {
  const raiz = (CONVERSORES[tipo] as (item: Item) => Bloco)(item);
  return {
    blocks: { languageVersion: 0, blocks: [{ ...raiz, ...posicao, deletable: false }] },
  };
}

function regra(r: Regra): Bloco {
  const q = r.quando;
  const condicoes: Bloco[] = [
    ...(q?.processos
      ? [bloco('ls_quando_processo', { PROCESSOS: listaParaTexto(q.processos) })]
      : []),
    ...(q?.cabecalhoInterno !== undefined
      ? [bloco('ls_quando_cabecalho', { CABECALHO: q.cabecalhoInterno })]
      : []),
    ...(q?.agrupamento !== undefined ? [bloco('ls_quando_grupo', { GRUPO: q.agrupamento })] : []),
  ];
  return bloco(
    'ls_regra',
    {
      NOME: r.nome,
      ID: r.id,
      ATIVA: r.ativa ?? true,
      CATEGORIA: r.categoria,
      SEVERIDADE: r.severidade,
      PRIORIDADE: r.prioridade,
      CASAR: r.casar ?? 'tudo',
    },
    {
      QUANDO: condicoes,
      PADRAO: r.padrao.map(elemento),
      RELATORIO: r.relatorio
        ? [
            bloco(
              'ls_relatorio',
              {
                ACAO: r.relatorio.acao,
                CAMPO: r.relatorio.campo ?? '',
                FRASE: r.relatorio.frase ?? '',
              },
              {},
              { escritos: r.relatorio.frase === '' ? ['frase'] : [] },
            ),
          ]
        : [],
    },
    {
      escritos: [...(r.ativa === true ? ['ativa'] : []), ...(r.casar === 'tudo' ? ['casar'] : [])],
    },
  );
}

function cabecalho(c: CabecalhoInterno): Bloco {
  return bloco(
    'ls_cabecalho',
    { ID: c.id, PROCESSOS: listaParaTexto(c.processos), CAMPO_NIVEL: c.campoNivel ?? '' },
    {
      PADRAO: c.padrao.map(elemento),
      NIVEIS: Object.entries(c.niveis ?? {}).map(([nivel, severidade]) =>
        bloco('ls_nivel', { NIVEL: nivel, SEVERIDADE: severidade }),
      ),
    },
  );
}

function agrupamento(a: Agrupamento): Bloco {
  const campos = {
    ID: a.id,
    PROCESSOS: listaParaTexto(a.processos),
    MAX_LINHAS: a.maxLinhas,
    INTERVALO: a.intervaloMaxSegundos,
  };
  return a.modo === 'continuacao'
    ? bloco('ls_grupo_continuacao', campos, { TRECHOS: (a.continuacao ?? []).map(trecho) })
    : bloco('ls_grupo_inicio_fim', campos, {
        INICIO: (a.inicio ?? []).map(trecho),
        FIM: (a.fim ?? []).map(trecho),
      });
}

function trecho(t: Trecho): Bloco {
  return bloco(
    'ls_trecho',
    { CASAR: t.casar ?? 'tudo' },
    { PADRAO: t.padrao.map(elemento) },
    { escritos: t.casar === 'tudo' ? ['casar'] : [] },
  );
}

function heartbeat(h: Heartbeat): Bloco {
  return bloco(
    'ls_heartbeat',
    {
      NOME: h.nome,
      ID: h.id,
      REGRA: h.regra,
      CHAVE: (h.chave ?? []).join(','),
      INTERVALO: h.intervaloSegundos,
      TOLERANCIA: h.toleranciaSegundos,
      SEVERIDADE: h.severidade,
    },
    {},
    { escritos: h.chave?.length === 0 ? ['chave'] : [] },
  );
}

function rajada(r: Rajada): Bloco {
  return bloco('ls_rajada', {
    ID: r.id,
    SEVERIDADE: r.severidadeMinima,
    JANELA: r.janelaSegundos,
    MINIMO: r.minimo,
  });
}

function elemento(e: Elemento): Bloco {
  switch (e.tipo) {
    case 'fixo':
      return bloco('ls_fixo', { TEXTO: e.texto });
    case 'variavel':
      return bloco('ls_variavel', {
        NOME: e.nome,
        FORMATO: e.formato,
        MASCARA: e.mascara ?? '',
      });
    case 'um_de':
      return bloco(
        'ls_um_de',
        { VALORES: e.valores.join('\n'), NOME: e.nome ?? '' },
        {},
        e.valores.some((v) => v.includes('\n')) ? { valores: e.valores } : {},
      );
    case 'espaco':
      return bloco('ls_espaco');
    case 'opcional':
      return bloco('ls_opcional', {}, { ITENS: e.itens.map(elemento) });
  }
}

function bloco(
  type: string,
  fields: Record<string, string | number | boolean> = {},
  entradas: Record<string, Bloco[]> = {},
  extras: Extras = {},
): Bloco {
  const inputs = Object.fromEntries(
    Object.entries(entradas)
      .filter(([, blocos]) => blocos.length)
      .map(([nome, blocos]) => [nome, { block: empilhar(blocos) }]),
  );
  const temExtras = !!extras.escritos?.length || !!extras.valores;
  return { type, fields, inputs, ...(temExtras ? { data: JSON.stringify(extras) } : {}) };
}

function empilhar(blocos: Bloco[]): Bloco {
  return blocos.reduceRight((abaixo, atual) => ({ ...atual, next: { block: abaixo } }));
}
