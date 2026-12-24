import * as Blockly from 'blockly/core';

import exemplo from '../../../../../../../../examples/orangepi.regras.json';
import { Severidade } from '../../../api/models';
import { ConjuntoRegras, Elemento, Item, Itens, TipoItem, TIPOS, Trecho } from '../modelo';
import { prepararBlocos } from './definicoes';
import { listaParaTexto, textoParaLista } from './listas';
import { jsonParaBlocos } from './para-blocos';
import { blocosParaJson, converter } from './para-json';

/** Passa pelo Blockly de verdade, inclusive pela gravação do estado, como a tela faz. */
function idaEVolta(tipo: TipoItem, item: Item): Item | undefined {
  const ws = new Blockly.Workspace();
  try {
    Blockly.serialization.workspaces.load({ ...jsonParaBlocos(tipo, item) }, ws);
    const estado = Blockly.serialization.workspaces.save(ws);
    Blockly.serialization.workspaces.load(estado, ws);
    expect(converter(ws).problemas).toEqual([]);
    return blocosParaJson(ws);
  } finally {
    ws.dispose();
  }
}

describe('conversão entre blocos e JSON', () => {
  beforeAll(() => prepararBlocos());

  it('devolve cada item do exemplo sem nenhuma diferença', () => {
    const conjunto = exemplo as unknown as ConjuntoRegras;
    let itens = 0;
    for (const tipo of TIPOS) {
      for (const item of conjunto[tipo] ?? []) {
        expect(idaEVolta(tipo, item), `${tipo}: ${item.id}`).toStrictEqual(item);
        itens++;
      }
    }
    expect(itens).toBe(22);
  });

  it('devolve 500 itens gerados ao acaso sem nenhuma diferença', () => {
    const acaso = new Acaso(20261224);
    for (let i = 0; i < 500; i++) {
      const tipo = TIPOS[i % TIPOS.length];
      const item = acaso.item(tipo);
      expect(idaEVolta(tipo, item), JSON.stringify(item)).toStrictEqual(item);
    }
  });

  it('mantém o nível "__proto__", que o JSON aceita', () => {
    const item = JSON.parse(
      '{"id":"a","processos":["p"],"padrao":[{"tipo":"espaco"}],"campoNivel":"n","niveis":{"__proto__":"ERRO","toString":"INFO"}}',
    ) as Item;
    expect(JSON.stringify(idaEVolta('cabecalhosInternos', item))).toBe(JSON.stringify(item));
  });

  it('dá o caminho de cada bloco, como na validação', () => {
    const ws = new Blockly.Workspace();
    const item: Item = {
      id: 'a',
      processos: ['p'],
      modo: 'inicio_fim',
      inicio: [{ padrao: [{ tipo: 'espaco' }] }],
      fim: [
        { padrao: [{ tipo: 'espaco' }] },
        { padrao: [{ tipo: 'espaco' }, { tipo: 'opcional', itens: [{ tipo: 'espaco' }] }] },
      ],
      maxLinhas: 2,
      intervaloMaxSegundos: 0,
    };
    Blockly.serialization.workspaces.load({ ...jsonParaBlocos('agrupamentos', item) }, ws);
    expect([...converter(ws).lugares.values()].sort()).toEqual([
      '',
      'fim[0]',
      'fim[0].padrao[0]',
      'fim[1]',
      'fim[1].padrao[0]',
      'fim[1].padrao[1]',
      'fim[1].padrao[1].itens[0]',
      'inicio[0]',
      'inicio[0].padrao[0]',
    ]);
    ws.dispose();
  });

  it('acusa o que o JSON não teria como guardar', () => {
    const ws = new Blockly.Workspace();
    const item = exemplo.regras[0] as Item;
    Blockly.serialization.workspaces.load({ ...jsonParaBlocos('regras', item) }, ws);
    const solto = ws.newBlock('ls_espaco');
    const repetida = ws.newBlock('ls_quando_cabecalho');
    ws.getBlocksByType('ls_quando_cabecalho')[0].nextConnection?.connect(
      repetida.previousConnection as Blockly.Connection,
    );
    const { problemas, item: lido } = converter(ws);
    expect(problemas.map((p) => p.bloco).sort()).toEqual([solto.id, repetida.id].sort());
    expect(lido).toEqual(item);
    ws.dispose();
  });

  it('usa as opções digitadas, e não as originais, depois de uma edição', () => {
    const ws = new Blockly.Workspace();
    const item = {
      ...exemplo.regras[0],
      padrao: [{ tipo: 'um_de', valores: ['a\nb', 'c'] }],
    } as Item;
    Blockly.serialization.workspaces.load({ ...jsonParaBlocos('regras', item) }, ws);
    ws.getBlocksByType('ls_um_de')[0].setFieldValue('x\n\n y ', 'VALORES');
    expect(blocosParaJson(ws)).toMatchObject({ padrao: [{ valores: ['x', ' y '] }] });
    ws.dispose();
  });
});

describe('lista separada por vírgula', () => {
  it('ignora espaços e vírgulas sobrando', () => {
    expect(textoParaLista(' CRON ,kernel,, a b , ')).toEqual(['CRON', 'kernel', 'a b']);
    expect(textoParaLista('')).toEqual([]);
  });

  it('protege o que faz parte do valor', () => {
    for (const lista of [
      ['a,b', 'c'],
      ['\\'],
      [' '],
      ['  a  ', '\\,'],
      ['a\\ ', ' ,'],
      ['C:\\x'],
    ]) {
      expect(textoParaLista(listaParaTexto(lista)), JSON.stringify(lista)).toEqual(lista);
    }
  });
});

/** Itens válidos pelo schema, com ênfase no que costuma se perder. A semente fixa torna a falha repetível. */
class Acaso {
  constructor(private estado: number) {}

  item(tipo: TipoItem): Item {
    const criar: { [T in TipoItem]: () => Itens[T] } = {
      regras: () => ({
        id: this.nome(),
        nome: this.texto(),
        ...this.talvez(() => ({ ativa: this.sorte() })),
        categoria: 'C' + this.inteiro(0, 999),
        severidade: this.um([...SEVERIDADES, 'DO_NIVEL'] as const),
        prioridade: this.um(['alta', 'normal', 'baixa'] as const),
        ...this.talvez(() => ({
          quando: this.um([
            { processos: this.textos() },
            { cabecalhoInterno: this.nome() },
            { agrupamento: this.nome(), processos: this.textos() },
            { processos: this.textos(), cabecalhoInterno: this.nome(), agrupamento: this.nome() },
          ]),
        })),
        ...this.casar(),
        padrao: this.padrao(),
        ...this.talvez(() => ({
          relatorio: this.um([
            { acao: 'distribuicao' as const, campo: this.nome(), ...this.frase() },
            {
              acao: this.um(['contar', 'listar', 'ignorar'] as const),
              ...this.talvez(() => ({ campo: this.nome() })),
              ...this.frase(),
            },
          ]),
        })),
      }),
      cabecalhosInternos: () => ({
        id: this.nome(),
        processos: this.textos(),
        padrao: this.padrao(),
        ...this.talvez(() => ({
          campoNivel: this.nome(),
          niveis: Object.fromEntries(
            this.varios(0, 4, () => [this.um([this.texto(), '', '7']), this.um(SEVERIDADES)]),
          ) as Record<string, Severidade>,
        })),
      }),
      agrupamentos: () => ({
        id: this.nome(),
        processos: this.textos(),
        ...(this.sorte()
          ? { modo: 'continuacao' as const, continuacao: this.trechos() }
          : { modo: 'inicio_fim' as const, inicio: this.trechos(), fim: this.trechos() }),
        maxLinhas: this.inteiro(2, 5000),
        intervaloMaxSegundos: this.inteiro(0, 3600),
      }),
      heartbeats: () => ({
        id: this.nome(),
        nome: this.texto(),
        regra: this.nome(),
        ...this.talvez(() => ({ chave: [...new Set(this.varios(0, 3, () => this.nome()))] })),
        intervaloSegundos: this.um([this.proximo() * 1e4 + 1e-9, 1e-7, 1e21, 11]),
        toleranciaSegundos: this.um([0, 0.1, this.proximo()]),
        severidade: this.um(SEVERIDADES),
      }),
      rajadas: () => ({
        id: this.nome(),
        severidadeMinima: this.um(SEVERIDADES),
        janelaSegundos: this.inteiro(1, 1e9),
        minimo: this.inteiro(2, 1e9),
      }),
    };
    return criar[tipo]();
  }

  private padrao(nivel = 0): Elemento[] {
    return this.varios(1, nivel ? 3 : 7, (): Elemento => {
      switch (this.inteiro(0, nivel < 4 ? 5 : 4)) {
        case 0:
          return { tipo: 'fixo', texto: this.texto() };
        case 1:
          return {
            tipo: 'variavel',
            nome: this.nome(),
            formato: this.um(['inteiro', 'decimal', 'palavra', 'texto', 'ip', 'classe_java']),
          };
        case 2:
          return {
            tipo: 'variavel',
            nome: this.nome(),
            formato: 'data_hora',
            mascara: this.texto(),
          };
        case 3:
          return {
            tipo: 'um_de',
            valores: this.textos(),
            ...this.talvez(() => ({ nome: this.nome() })),
          };
        case 4:
          return { tipo: 'espaco' };
        default:
          return { tipo: 'opcional', itens: this.padrao(nivel + 1) };
      }
    });
  }

  private trechos(): Trecho[] {
    return this.varios(1, 3, () => ({ ...this.casar(), padrao: this.padrao(2) }));
  }

  private casar() {
    return this.talvez(() => ({ casar: this.um(['tudo', 'inicio', 'contem'] as const) }));
  }

  private frase() {
    return this.talvez(() => ({ frase: this.um(['', this.texto()]) }));
  }

  private textos(): string[] {
    return [...new Set(this.varios(1, 4, () => this.texto()))];
  }

  private texto(): string {
    const partes = [' ', '  ', ',', '\\', '\n', '\t', '\r', '·', '%1', '%{BKY_X}', '&#10;', '<b>'];
    const comuns = [
      'a',
      'erro',
      'É',
      '日本',
      '🙂',
      '{x}',
      '"',
      "'",
      '0',
      'null',
      '[',
      ']',
      '(',
      '$',
    ];
    return this.varios(1, 6, () => this.um(this.sorte() ? partes : comuns)).join('');
  }

  private nome(): string {
    return this.um(['a', 'pino', 'x_1', 'constructor', 'valor']) + this.inteiro(0, 99);
  }

  private talvez<T extends object>(criar: () => T): Partial<T> {
    return this.sorte() ? criar() : {};
  }

  private varios<T>(de: number, ate: number, criar: () => T): T[] {
    return Array.from({ length: this.inteiro(de, ate) }, criar);
  }

  private um<T>(opcoes: readonly T[]): T {
    return opcoes[this.inteiro(0, opcoes.length - 1)];
  }

  private sorte(): boolean {
    return this.proximo() < 0.5;
  }

  private inteiro(de: number, ate: number): number {
    return de + Math.floor(this.proximo() * (ate - de + 1));
  }

  /** mulberry32 */
  private proximo(): number {
    this.estado = (this.estado + 0x6d2b79f5) | 0;
    let t = Math.imul(this.estado ^ (this.estado >>> 15), 1 | this.estado);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  }
}

const SEVERIDADES = ['CRITICO', 'ERRO', 'AVISO', 'INFO'] as const;
