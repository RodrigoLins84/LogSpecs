import * as Blockly from 'blockly/core';

import { ConjuntoRegras, TIPOS } from '../modelo';
import { definirContexto } from './contexto';
import { atualizarReferencias, DISPONIVEIS, prepararBlocos, RAIZES } from './definicoes';

const ENTRADAS: [string, string, string][] = [
  ['ls_regra', 'QUANDO', 'Condicao'],
  ['ls_regra', 'PADRAO', 'Elemento'],
  ['ls_regra', 'RELATORIO', 'Relatorio'],
  ['ls_opcional', 'ITENS', 'Elemento'],
  ['ls_cabecalho', 'PADRAO', 'Elemento'],
  ['ls_cabecalho', 'NIVEIS', 'Nivel'],
  ['ls_grupo_continuacao', 'TRECHOS', 'Trecho'],
  ['ls_grupo_inicio_fim', 'INICIO', 'Trecho'],
  ['ls_grupo_inicio_fim', 'FIM', 'Trecho'],
  ['ls_trecho', 'PADRAO', 'Elemento'],
];

const ENCAIXES: Record<string, string> = {
  ls_quando_processo: 'Condicao',
  ls_quando_cabecalho: 'Condicao',
  ls_quando_grupo: 'Condicao',
  ls_fixo: 'Elemento',
  ls_variavel: 'Elemento',
  ls_um_de: 'Elemento',
  ls_espaco: 'Elemento',
  ls_opcional: 'Elemento',
  ls_relatorio: 'Relatorio',
  ls_nivel: 'Nivel',
  ls_trecho: 'Trecho',
};

describe('definições dos blocos', () => {
  let ws: Blockly.Workspace;

  beforeEach(() => {
    prepararBlocos();
    ws = new Blockly.Workspace();
  });

  afterEach(() => ws.dispose());

  const encaixa = (a: Blockly.Connection | null, b: Blockly.Connection | null) =>
    !!a && !!b && ws.connectionChecker.canConnect(a, b, false);

  it('cria os 17 blocos', () => {
    const tipos = [...Object.keys(RAIZES), ...Object.keys(ENCAIXES)];
    expect(tipos).toHaveLength(17);
    for (const tipo of tipos) {
      expect(ws.newBlock(tipo).getTooltip(), tipo).not.toBe('');
    }
  });

  it('só encaixa em cada entrada o que faz sentido', () => {
    for (const [dono, entrada, aceito] of ENTRADAS) {
      const conexao = ws.newBlock(dono).getInput(entrada)?.connection ?? null;
      for (const [tipo, encaixe] of Object.entries(ENCAIXES)) {
        expect(
          encaixa(conexao, ws.newBlock(tipo).previousConnection),
          `${tipo} em ${dono}.${entrada}`,
        ).toBe(encaixe === aceito);
      }
    }
  });

  it('só empilha blocos do mesmo tipo, e um relatório por regra', () => {
    for (const [cima, tipoDeCima] of Object.entries(ENCAIXES)) {
      for (const [baixo, tipoDeBaixo] of Object.entries(ENCAIXES)) {
        expect(
          encaixa(ws.newBlock(cima).nextConnection, ws.newBlock(baixo).previousConnection),
          `${baixo} embaixo de ${cima}`,
        ).toBe(tipoDeCima === tipoDeBaixo && tipoDeCima !== 'Relatorio');
      }
    }
  });

  it('não encaixa um bloco raiz em lugar nenhum', () => {
    for (const tipo of Object.keys(RAIZES)) {
      const raiz = ws.newBlock(tipo);
      expect(raiz.previousConnection).toBeNull();
      expect(raiz.nextConnection).toBeNull();
      expect(raiz.outputConnection).toBeNull();
    }
  });

  it('oferece só blocos que têm onde encaixar em cada tipo de item', () => {
    for (const tipo of TIPOS) {
      const raizes = Object.keys(RAIZES).filter((r) => RAIZES[r] === tipo);
      const blocos = DISPONIVEIS[tipo].flatMap((g) => g.blocos);
      const donos = new Set([...raizes, ...blocos]);
      const aceitos = ENTRADAS.filter(([dono]) => donos.has(dono)).map(([, , aceito]) => aceito);
      expect(new Set(blocos.map((b) => ENCAIXES[b])), tipo).toEqual(new Set(aceitos));
    }
  });

  it('mostra a máscara só em data e hora', () => {
    const variavel = ws.newBlock('ls_variavel');
    expect(variavel.getField('MASCARA')?.isVisible()).toBe(false);
    variavel.setFieldValue('data_hora', 'FORMATO');
    expect(variavel.getField('MASCARA')?.isVisible()).toBe(true);
    variavel.setFieldValue('inteiro', 'FORMATO');
    expect(variavel.getField('MASCARA')?.isVisible()).toBe(false);
  });

  it('não esconde um campo do relatório que tem valor', () => {
    const relatorio = ws.newBlock('ls_relatorio');
    expect(relatorio.getField('CAMPO')?.isVisible()).toBe(false);
    relatorio.setFieldValue('distribuicao', 'ACAO');
    relatorio.setFieldValue('pino', 'CAMPO');
    relatorio.setFieldValue('listar', 'ACAO');
    expect(relatorio.getField('CAMPO')?.isVisible()).toBe(true);
    expect(relatorio.getField('FRASE')?.isVisible()).toBe(true);
    relatorio.setFieldValue('', 'CAMPO');
    atualizarReferencias(ws);
    expect(relatorio.getField('CAMPO')?.isVisible()).toBe(false);
  });

  it('mostra os espaços das pontas do texto fixo sem mudar o valor', () => {
    const fixo = ws.newBlock('ls_fixo');
    fixo.setFieldValue(' para  pino · ', 'TEXTO');
    expect(fixo.getField('TEXTO')?.getText()).toBe('·para  pino ··');
    expect(fixo.getFieldValue('TEXTO')).toBe(' para  pino · ');
  });

  it('entende a vírgula decimal', () => {
    const heartbeat = ws.newBlock('ls_heartbeat');
    heartbeat.setFieldValue('1,5', 'INTERVALO');
    expect(heartbeat.getFieldValue('INTERVALO')).toBe(1.5);
    heartbeat.setFieldValue('0.25', 'INTERVALO');
    expect(heartbeat.getFieldValue('INTERVALO')).toBe(0.25);
  });

  describe('listas', () => {
    let conjunto: ConjuntoRegras;
    const opcoes = (bloco: Blockly.Block, campo: string) =>
      (bloco.getField(campo) as Blockly.FieldDropdown).getOptions(false);

    beforeEach(() => {
      conjunto = {
        versao: '1.0',
        nome: 'x',
        cabecalhosInternos: [{ id: 'jboss', processos: ['p'], padrao: [] }],
        agrupamentos: [
          {
            id: 'pilha',
            processos: ['p'],
            modo: 'continuacao',
            continuacao: [{ padrao: [{ tipo: 'variavel', nome: 'causa', formato: 'texto' }] }],
            maxLinhas: 2,
            intervaloMaxSegundos: 1,
          },
        ],
        regras: [
          {
            id: 'leitura',
            nome: 'Leitura',
            categoria: 'X',
            severidade: 'INFO',
            prioridade: 'alta',
            padrao: [
              { tipo: 'variavel', nome: 'pino', formato: 'inteiro' },
              { tipo: 'opcional', itens: [{ tipo: 'um_de', valores: ['a'], nome: 'modo' }] },
            ],
          },
        ],
      };
      definirContexto(ws, () => conjunto);
    });

    it('acompanham os cabeçalhos, os agrupamentos e as regras do conjunto', () => {
      expect(opcoes(ws.newBlock('ls_quando_cabecalho'), 'CABECALHO').map((o) => o[1])).toEqual([
        '',
        'jboss',
      ]);
      expect(opcoes(ws.newBlock('ls_quando_grupo'), 'GRUPO').map((o) => o[1])).toEqual([
        '',
        'pilha',
      ]);
      const heartbeat = ws.newBlock('ls_heartbeat');
      expect(opcoes(heartbeat, 'REGRA').map((o) => o[1])).toEqual(['', 'leitura']);
      conjunto.regras.push({ ...conjunto.regras[0], id: 'outra' });
      expect(opcoes(heartbeat, 'REGRA').map((o) => o[1])).toEqual(['', 'leitura', 'outra']);
    });

    it('mantêm e apontam uma referência que não existe', () => {
      const bloco = ws.newBlock('ls_quando_cabecalho');
      bloco.setFieldValue('jboss', 'CABECALHO');
      expect(bloco.getField('CABECALHO')?.getText()).toBe('jboss');
      conjunto.cabecalhosInternos = [];
      atualizarReferencias(ws);
      expect(bloco.getFieldValue('CABECALHO')).toBe('jboss');
      expect(bloco.getField('CABECALHO')?.getText()).toBe('jboss (não existe)');
    });

    it('trazem as variáveis da regra aberta e do agrupamento que ela exige', () => {
      const regra = ws.newBlock('ls_regra');
      const encaixar = (entrada: string, tipo: string) => {
        const bloco = ws.newBlock(tipo);
        regra
          .getInput(entrada)
          ?.connection?.connect(bloco.previousConnection as Blockly.Connection);
        return bloco;
      };
      encaixar('PADRAO', 'ls_variavel').setFieldValue('valor', 'NOME');
      const relatorio = encaixar('RELATORIO', 'ls_relatorio');
      expect(opcoes(relatorio, 'CAMPO').map((o) => o[1])).toEqual(['', 'valor']);
      encaixar('QUANDO', 'ls_quando_grupo').setFieldValue('pilha', 'GRUPO');
      expect(opcoes(relatorio, 'CAMPO').map((o) => o[1])).toEqual(['', 'valor', 'causa']);
    });

    it('trazem as variáveis do cabeçalho aberto para o campo do nível', () => {
      const cabecalho = ws.newBlock('ls_cabecalho');
      const variavel = ws.newBlock('ls_variavel');
      variavel.setFieldValue('nivel', 'NOME');
      cabecalho
        .getInput('PADRAO')
        ?.connection?.connect(variavel.previousConnection as Blockly.Connection);
      expect(opcoes(cabecalho, 'CAMPO_NIVEL').map((o) => o[1])).toEqual(['', 'nivel']);
    });

    it('acrescentam e tiram variáveis da chave do heartbeat', () => {
      const heartbeat = ws.newBlock('ls_heartbeat');
      heartbeat.setFieldValue('leitura', 'REGRA');
      expect(opcoes(heartbeat, 'CHAVE')).toEqual([
        ['(nenhuma)', ''],
        ['Acrescentar pino', 'pino'],
        ['Acrescentar modo', 'modo'],
      ]);
      heartbeat.setFieldValue('pino,sumiu', 'CHAVE');
      expect(heartbeat.getField('CHAVE')?.getText()).toBe('pino, sumiu (não existe)');
      expect(opcoes(heartbeat, 'CHAVE').slice(1)).toEqual([
        ['Acrescentar modo', 'pino,sumiu,modo'],
        ['Tirar pino', 'sumiu'],
        ['Tirar sumiu (não existe)', 'pino'],
      ]);
    });
  });
});
