import * as Blockly from 'blockly/core';

import { Severidade } from '../../../api/models';
import {
  Agrupamento,
  CabecalhoInterno,
  Casar,
  Elemento,
  Heartbeat,
  Item,
  Quando,
  Rajada,
  Regra,
  Relatorio,
  Trecho,
} from '../modelo';
import { textoParaLista } from './listas';

/**
 * O que o JSON distingue e os campos do bloco não mostram. Vai em `block.data`.
 *
 * - `escritos`: campos opcionais que estavam no JSON com o valor padrão;
 * - `valores`: opções de `um_de` que não cabem em um campo com uma por linha.
 */
export interface Extras {
  escritos?: string[];
  valores?: string[];
}

export interface ProblemaNoBloco {
  bloco: string;
  mensagem: string;
}

export interface Conversao {
  /** Indefinido se o espaço de trabalho não tem um bloco raiz. */
  item: Item | undefined;
  /** Id de cada bloco e o caminho dele dentro do item: `padrao[1]`. A raiz tem o caminho vazio. */
  lugares: Map<string, string>;
  /** O que os blocos permitem montar e o JSON não teria como guardar. */
  problemas: ProblemaNoBloco[];
}

export function blocosParaJson(workspace: Blockly.Workspace): Item | undefined {
  return converter(workspace).item;
}

export function converter(workspace: Blockly.Workspace): Conversao {
  const leitura = new Leitura();
  const topo = workspace.getTopBlocks(true).filter((b) => !b.isInsertionMarker());
  const raiz = topo.find((b) => b.type in LEITORES);
  for (const solto of topo.filter((b) => b !== raiz)) {
    leitura.problema(solto, 'Este bloco está solto e não faz parte do item. Encaixe ou apague.');
  }
  return {
    item: raiz && LEITORES[raiz.type](raiz, leitura),
    lugares: leitura.lugares,
    problemas: leitura.problemas,
  };
}

export function lerRegra(raiz: Blockly.Block): Regra {
  return regra(raiz, new Leitura());
}

export function lerPadrao(bloco: Blockly.Block, entrada: string): Elemento[] {
  return padrao(bloco, entrada, '', new Leitura());
}

class Leitura {
  readonly lugares = new Map<string, string>();
  readonly problemas: ProblemaNoBloco[] = [];

  problema(bloco: Blockly.Block, mensagem: string): void {
    this.problemas.push({ bloco: bloco.id, mensagem });
  }
}

const LEITORES: Record<string, (raiz: Blockly.Block, leitura: Leitura) => Item> = {
  ls_regra: regra,
  ls_cabecalho: cabecalho,
  ls_grupo_continuacao: grupo,
  ls_grupo_inicio_fim: grupo,
  ls_heartbeat: heartbeat,
  ls_rajada: rajada,
};

function regra(raiz: Blockly.Block, leitura: Leitura): Regra {
  leitura.lugares.set(raiz.id, '');
  const ativa = raiz.getFieldValue('ATIVA') === 'TRUE';
  const condicoes = quando(raiz, leitura);
  const relatorios = pilha(raiz, 'RELATORIO');
  return {
    id: valor(raiz, 'ID'),
    nome: valor(raiz, 'NOME'),
    ...(!ativa || escrito(raiz, 'ativa') ? { ativa } : {}),
    categoria: valor(raiz, 'CATEGORIA'),
    severidade: valor<Regra['severidade']>(raiz, 'SEVERIDADE'),
    prioridade: valor<Regra['prioridade']>(raiz, 'PRIORIDADE'),
    ...(condicoes ? { quando: condicoes } : {}),
    ...casar(raiz),
    padrao: padrao(raiz, 'PADRAO', 'padrao', leitura),
    ...(relatorios.length ? { relatorio: relatorio(relatorios[0], leitura) } : {}),
  };
}

const CONDICOES: Record<string, { campo: keyof Quando; nome: string }> = {
  ls_quando_processo: { campo: 'processos', nome: 'processo' },
  ls_quando_cabecalho: { campo: 'cabecalhoInterno', nome: 'cabeçalho interno' },
  ls_quando_grupo: { campo: 'agrupamento', nome: 'agrupamento' },
};

function quando(raiz: Blockly.Block, leitura: Leitura): Quando | undefined {
  const resultado: Quando = {};
  const blocos = pilha(raiz, 'QUANDO');
  for (const bloco of blocos) {
    const { campo, nome } = CONDICOES[bloco.type];
    if (campo in resultado) {
      leitura.problema(bloco, `Já existe uma condição de ${nome}. Junte as duas em um bloco só.`);
      continue;
    }
    leitura.lugares.set(bloco.id, `quando.${campo}`);
    if (campo === 'processos') {
      resultado.processos = textoParaLista(valor(bloco, 'PROCESSOS'));
    } else {
      resultado[campo] = valor(bloco, campo === 'agrupamento' ? 'GRUPO' : 'CABECALHO');
    }
  }
  return blocos.length ? resultado : undefined;
}

function relatorio(bloco: Blockly.Block, leitura: Leitura): Relatorio {
  leitura.lugares.set(bloco.id, 'relatorio');
  const campo = valor(bloco, 'CAMPO');
  const frase = valor(bloco, 'FRASE');
  return {
    acao: valor<Relatorio['acao']>(bloco, 'ACAO'),
    ...(campo ? { campo } : {}),
    ...(frase || escrito(bloco, 'frase') ? { frase } : {}),
  };
}

function cabecalho(raiz: Blockly.Block, leitura: Leitura): CabecalhoInterno {
  leitura.lugares.set(raiz.id, '');
  const campoNivel = valor(raiz, 'CAMPO_NIVEL');
  const blocos = pilha(raiz, 'NIVEIS');
  const niveis = new Map<string, Severidade>();
  for (const bloco of blocos) {
    const nivel = valor(bloco, 'NIVEL');
    if (niveis.has(nivel)) {
      leitura.problema(bloco, `O nível "${nivel}" já foi convertido em outro bloco.`);
      continue;
    }
    leitura.lugares.set(bloco.id, `niveis.${nivel}`);
    niveis.set(nivel, valor<Severidade>(bloco, 'SEVERIDADE'));
  }
  return {
    id: valor(raiz, 'ID'),
    processos: textoParaLista(valor(raiz, 'PROCESSOS')),
    padrao: padrao(raiz, 'PADRAO', 'padrao', leitura),
    ...(campoNivel ? { campoNivel } : {}),
    // Os dois campos andam juntos. Se só um estiver preenchido, a validação avisa.
    ...(campoNivel || blocos.length ? { niveis: Object.fromEntries(niveis) } : {}),
  };
}

function grupo(raiz: Blockly.Block, leitura: Leitura): Agrupamento {
  leitura.lugares.set(raiz.id, '');
  return {
    id: valor(raiz, 'ID'),
    processos: textoParaLista(valor(raiz, 'PROCESSOS')),
    ...(raiz.type === 'ls_grupo_continuacao'
      ? {
          modo: 'continuacao' as const,
          continuacao: trechos(raiz, 'TRECHOS', 'continuacao', leitura),
        }
      : {
          modo: 'inicio_fim' as const,
          inicio: trechos(raiz, 'INICIO', 'inicio', leitura),
          fim: trechos(raiz, 'FIM', 'fim', leitura),
        }),
    maxLinhas: numero(raiz, 'MAX_LINHAS'),
    intervaloMaxSegundos: numero(raiz, 'INTERVALO'),
  };
}

function trechos(
  raiz: Blockly.Block,
  entrada: string,
  caminho: string,
  leitura: Leitura,
): Trecho[] {
  return pilha(raiz, entrada).map((bloco, i) => {
    const local = `${caminho}[${i}]`;
    leitura.lugares.set(bloco.id, local);
    return { ...casar(bloco), padrao: padrao(bloco, 'PADRAO', `${local}.padrao`, leitura) };
  });
}

function heartbeat(raiz: Blockly.Block, leitura: Leitura): Heartbeat {
  leitura.lugares.set(raiz.id, '');
  const chave = valor(raiz, 'CHAVE');
  return {
    id: valor(raiz, 'ID'),
    nome: valor(raiz, 'NOME'),
    regra: valor(raiz, 'REGRA'),
    ...(chave || escrito(raiz, 'chave') ? { chave: chave ? chave.split(',') : [] } : {}),
    intervaloSegundos: numero(raiz, 'INTERVALO'),
    toleranciaSegundos: numero(raiz, 'TOLERANCIA'),
    severidade: valor<Heartbeat['severidade']>(raiz, 'SEVERIDADE'),
  };
}

function rajada(raiz: Blockly.Block, leitura: Leitura): Rajada {
  leitura.lugares.set(raiz.id, '');
  return {
    id: valor(raiz, 'ID'),
    severidadeMinima: valor<Rajada['severidadeMinima']>(raiz, 'SEVERIDADE'),
    janelaSegundos: numero(raiz, 'JANELA'),
    minimo: numero(raiz, 'MINIMO'),
  };
}

function padrao(
  dono: Blockly.Block,
  entrada: string,
  caminho: string,
  leitura: Leitura,
): Elemento[] {
  return pilha(dono, entrada).map((bloco, i) => {
    const local = `${caminho}[${i}]`;
    leitura.lugares.set(bloco.id, local);
    return elemento(bloco, local, leitura);
  });
}

function elemento(bloco: Blockly.Block, caminho: string, leitura: Leitura): Elemento {
  switch (bloco.type) {
    case 'ls_fixo':
      return { tipo: 'fixo', texto: valor(bloco, 'TEXTO') };
    case 'ls_variavel': {
      const formato = valor(bloco, 'FORMATO');
      return {
        tipo: 'variavel',
        nome: valor(bloco, 'NOME'),
        formato,
        ...(formato === 'data_hora' ? { mascara: valor(bloco, 'MASCARA') } : {}),
      };
    }
    case 'ls_um_de': {
      const nome = valor(bloco, 'NOME');
      return { tipo: 'um_de', valores: opcoes(bloco), ...(nome ? { nome } : {}) };
    }
    case 'ls_espaco':
      return { tipo: 'espaco' };
    case 'ls_opcional':
      return { tipo: 'opcional', itens: padrao(bloco, 'ITENS', `${caminho}.itens`, leitura) };
    default:
      throw new Error(`Bloco desconhecido em um padrão: ${bloco.type}`);
  }
}

function opcoes(bloco: Blockly.Block): string[] {
  const texto = valor(bloco, 'VALORES');
  const originais = extras(bloco).valores;
  // Enquanto o campo não for editado, valem as opções originais.
  return originais?.join('\n') === texto ? originais : texto.split('\n').filter(Boolean);
}

function casar(bloco: Blockly.Block): { casar?: Casar } {
  const escolha = valor<Casar>(bloco, 'CASAR');
  return escolha !== 'tudo' || escrito(bloco, 'casar') ? { casar: escolha } : {};
}

function pilha(dono: Blockly.Block, entrada: string): Blockly.Block[] {
  const blocos: Blockly.Block[] = [];
  let bloco = dono.getInputTargetBlock(entrada);
  while (bloco) {
    if (!bloco.isInsertionMarker()) {
      blocos.push(bloco);
    }
    bloco = bloco.getNextBlock();
  }
  return blocos;
}

function valor<T extends string = string>(bloco: Blockly.Block, campo: string): T {
  return String(bloco.getFieldValue(campo) ?? '') as T;
}

function numero(bloco: Blockly.Block, campo: string): number {
  return Number(bloco.getFieldValue(campo));
}

function escrito(bloco: Blockly.Block, campo: string): boolean {
  return extras(bloco).escritos?.includes(campo) ?? false;
}

function extras(bloco: Blockly.Block): Extras {
  return bloco.data ? (JSON.parse(bloco.data) as Extras) : {};
}
