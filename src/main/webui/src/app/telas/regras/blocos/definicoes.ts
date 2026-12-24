import { FieldMultilineInput } from '@blockly/field-multilineinput';
import * as Blockly from 'blockly/core';

import { TipoItem, variaveisDaRegra, variaveisDoPadrao } from '../modelo';
import {
  CampoLinhas,
  CampoNumero,
  CampoReferencia,
  CampoTextoExato,
  CampoVariaveis,
} from './campos';
import { conjuntoDe } from './contexto';
import { lerPadrao, lerRegra } from './para-json';
import { usarPortugues } from './textos';

type Opcoes = [string, string][];

const SEVERIDADES: Opcoes = [
  ['Crítico', 'CRITICO'],
  ['Erro', 'ERRO'],
  ['Aviso', 'AVISO'],
  ['Informação', 'INFO'],
];
const CASAR: Opcoes = [
  ['a mensagem inteira', 'tudo'],
  ['o início da mensagem', 'inicio'],
  ['qualquer parte da mensagem', 'contem'],
];
const FORMATOS: Opcoes = [
  ['inteiro', 'inteiro'],
  ['decimal', 'decimal'],
  ['palavra', 'palavra'],
  ['texto', 'texto'],
  ['endereço IP', 'ip'],
  ['caminho', 'caminho'],
  ['duração', 'duracao'],
  ['hexadecimal', 'hexadecimal'],
  ['classe Java', 'classe_java'],
  ['data e hora', 'data_hora'],
];
const ACOES: Opcoes = [
  ['só contar', 'contar'],
  ['listar cada evento', 'listar'],
  ['mostrar a distribuição', 'distribuicao'],
  ['só somar no total', 'ignorar'],
];

/** Cada bloco raiz é um item de uma lista do JSON. */
export const RAIZES: Record<string, TipoItem> = {
  ls_regra: 'regras',
  ls_cabecalho: 'cabecalhosInternos',
  ls_grupo_continuacao: 'agrupamentos',
  ls_grupo_inicio_fim: 'agrupamentos',
  ls_heartbeat: 'heartbeats',
  ls_rajada: 'rajadas',
};

const PADRAO = ['ls_fixo', 'ls_variavel', 'ls_um_de', 'ls_espaco', 'ls_opcional'];

/** Blocos oferecidos ao lado do espaço de trabalho, por tipo de item. */
export const DISPONIVEIS: Record<TipoItem, { titulo: string; blocos: string[] }[]> = {
  regras: [
    { titulo: 'Quando', blocos: ['ls_quando_processo', 'ls_quando_cabecalho', 'ls_quando_grupo'] },
    { titulo: 'Padrão', blocos: PADRAO },
    { titulo: 'No relatório', blocos: ['ls_relatorio'] },
  ],
  cabecalhosInternos: [
    { titulo: 'Padrão', blocos: PADRAO },
    { titulo: 'Níveis', blocos: ['ls_nivel'] },
  ],
  agrupamentos: [
    { titulo: 'Trechos', blocos: ['ls_trecho'] },
    { titulo: 'Padrão', blocos: PADRAO },
  ],
  heartbeats: [],
  rajadas: [],
};

const texto = (nome: string, valor = '') =>
  new Blockly.FieldTextInput(valor, null, { ariaTypeName: nome, spellcheck: false });
const exato = (nome: string) =>
  new CampoTextoExato('', null, { ariaTypeName: nome, spellcheck: false });
const lista = (nome: string, opcoes: Opcoes, mudou?: (valor: string) => void) =>
  new Blockly.FieldDropdown(
    // Como função, o Blockly não separa o começo e o fim comuns às opções.
    () => opcoes,
    mudou &&
      ((valor) => {
        mudou(valor);
        return valor;
      }),
    { ariaTypeName: nome },
  );
const numero = (nome: string, valor: number) =>
  new CampoNumero(valor, null, null, null, null, { ariaTypeName: nome });

function empilhavel(bloco: Blockly.Block, tipo: string, estilo: string): void {
  bloco.setPreviousStatement(true, tipo);
  bloco.setNextStatement(true, tipo);
  bloco.setStyle(estilo);
}

function processos(bloco: Blockly.Block): void {
  bloco
    .appendDummyInput()
    .appendField('nos processos')
    .appendField(texto('processos, separados por vírgula'), 'PROCESSOS');
}

function limites(bloco: Blockly.Block): void {
  bloco
    .appendDummyInput()
    .appendField('até')
    .appendField(numero('máximo de linhas', 500), 'MAX_LINHAS')
    .appendField('linhas, com no máximo')
    .appendField(numero('intervalo máximo, em segundos', 2), 'INTERVALO')
    .appendField('segundos entre elas');
}

/** Um campo que não se aplica some, a não ser que tenha um valor: nada fica escondido no JSON. */
function mostrarCampos(bloco: Blockly.Block, campos: string[], mostrar: boolean): void {
  let mudou = false;
  for (const nome of campos) {
    const campo = bloco.getField(nome);
    if (campo && campo.isVisible() !== mostrar) {
      campo.setVisible(mostrar);
      mudou = true;
    }
  }
  if (mudou && bloco.rendered) {
    (bloco as Blockly.BlockSvg).queueRender();
  }
}

function camposDoRelatorio(bloco: Blockly.Block, acao = bloco.getFieldValue('ACAO')): void {
  mostrarCampos(
    bloco,
    ['ROTULO_CAMPO', 'CAMPO'],
    acao === 'distribuicao' || !!bloco.getFieldValue('CAMPO'),
  );
  mostrarCampos(
    bloco,
    ['ROTULO_FRASE', 'FRASE'],
    acao === 'listar' || !!bloco.getFieldValue('FRASE'),
  );
}

type Definicao = (this: Blockly.Block) => void;

const BLOCOS: Record<string, { ajuda: string; init: Definicao }> = {
  ls_regra: {
    ajuda: 'Reconhece uma mensagem e diz como ela entra no resultado.',
    init() {
      this.appendDummyInput()
        .appendField('Regra')
        .appendField(texto('nome'), 'NOME')
        .appendField('id')
        .appendField(texto('id'), 'ID')
        .appendField('ativa')
        .appendField(
          new Blockly.FieldCheckbox('TRUE', undefined, { ariaTypeName: 'ativa' }),
          'ATIVA',
        );
      this.appendDummyInput()
        .appendField('categoria')
        .appendField(texto('categoria'), 'CATEGORIA')
        .appendField('severidade')
        .appendField(
          lista('severidade', [['A do nível do log', 'DO_NIVEL'], ...SEVERIDADES]),
          'SEVERIDADE',
        )
        .appendField('prioridade')
        .appendField(
          lista('prioridade', [
            ['alta', 'alta'],
            ['normal', 'normal'],
            ['baixa', 'baixa'],
          ]),
          'PRIORIDADE',
        );
      this.appendStatementInput('QUANDO').setCheck('Condicao').appendField('quando');
      this.appendDummyInput()
        .appendField('o padrão casa com')
        .appendField(lista('casar com', CASAR), 'CASAR');
      this.appendStatementInput('PADRAO').setCheck('Elemento').appendField('padrão');
      this.appendStatementInput('RELATORIO').setCheck('Relatorio').appendField('no relatório');
      this.setStyle('raiz');
    },
  },
  ls_quando_processo: {
    ajuda: 'A linha vem de um destes processos. Separe por vírgula.',
    init() {
      this.appendDummyInput()
        .appendField('o processo é')
        .appendField(texto('processos, separados por vírgula'), 'PROCESSOS');
      empilhavel(this, 'Condicao', 'condicao');
    },
  },
  ls_quando_cabecalho: {
    ajuda: 'A linha tem este cabeçalho interno.',
    init() {
      this.appendDummyInput()
        .appendField('o cabeçalho interno é')
        .appendField(
          new CampoReferencia(
            (b) => (conjuntoDe(b)?.cabecalhosInternos ?? []).map((c) => c.id),
            '(escolha)',
            { ariaTypeName: 'cabeçalho interno' },
          ),
          'CABECALHO',
        );
      empilhavel(this, 'Condicao', 'condicao');
    },
  },
  ls_quando_grupo: {
    ajuda: 'O evento foi formado por este agrupamento de linhas.',
    init() {
      this.appendDummyInput()
        .appendField('o agrupamento é')
        .appendField(
          new CampoReferencia(
            (b) => (conjuntoDe(b)?.agrupamentos ?? []).map((a) => a.id),
            '(escolha)',
            { ariaTypeName: 'agrupamento' },
          ),
          'GRUPO',
        );
      empilhavel(this, 'Condicao', 'condicao');
    },
  },
  ls_fixo: {
    ajuda:
      'Texto igual ao escrito. Cada sequência de espaços casa com um ou mais. ' +
      'Os espaços das pontas aparecem como ·',
    init() {
      this.appendDummyInput().appendField('texto').appendField(exato('texto fixo'), 'TEXTO');
      empilhavel(this, 'Elemento', 'fixo');
    },
  },
  ls_variavel: {
    ajuda: 'Guarda um valor da mensagem com este nome.',
    init() {
      this.appendDummyInput()
        .appendField('variável')
        .appendField(texto('nome da variável'), 'NOME')
        .appendField('formato')
        .appendField(
          lista('formato', FORMATOS, (formato) =>
            mostrarCampos(this, ['ROTULO_MASCARA', 'MASCARA'], formato === 'data_hora'),
          ),
          'FORMATO',
        )
        .appendField('máscara', 'ROTULO_MASCARA')
        .appendField(exato('máscara da data e hora'), 'MASCARA');
      mostrarCampos(this, ['ROTULO_MASCARA', 'MASCARA'], false);
      empilhavel(this, 'Elemento', 'variavel');
    },
  },
  ls_um_de: {
    ajuda: 'Uma destas opções, uma por linha. Com um nome, a encontrada é guardada.',
    init() {
      this.appendDummyInput()
        .appendField('um de')
        .appendField(
          new CampoLinhas('', undefined, {
            ariaTypeName: 'opções, uma por linha',
            spellcheck: false,
          }),
          'VALORES',
        )
        .appendField('guardar em')
        .appendField(texto('nome da variável, opcional'), 'NOME');
      empilhavel(this, 'Elemento', 'variavel');
    },
  },
  ls_espaco: {
    ajuda: 'Um ou mais espaços ou tabulações.',
    init() {
      this.appendDummyInput().appendField('espaço');
      empilhavel(this, 'Elemento', 'fixo');
    },
  },
  ls_opcional: {
    ajuda: 'Trecho que pode faltar.',
    init() {
      this.appendStatementInput('ITENS').setCheck('Elemento').appendField('opcional');
      empilhavel(this, 'Elemento', 'opcional');
    },
  },
  ls_relatorio: {
    ajuda: 'Como os eventos desta regra aparecem no relatório. Sem este bloco, só são contados.',
    init() {
      this.appendDummyInput()
        .appendField(
          lista('ação no relatório', ACOES, (acao) => camposDoRelatorio(this, acao)),
          'ACAO',
        )
        .appendField('de', 'ROTULO_CAMPO')
        .appendField(
          new CampoReferencia(
            (b) => {
              const raiz = b.getRootBlock();
              const conjunto = conjuntoDe(b);
              return conjunto && raiz.type === 'ls_regra'
                ? variaveisDaRegra(lerRegra(raiz), conjunto)
                : [];
            },
            '(escolha)',
            { ariaTypeName: 'variável da distribuição' },
          ),
          'CAMPO',
        )
        .appendField('com a frase', 'ROTULO_FRASE')
        .appendField(exato('frase, com variáveis entre chaves'), 'FRASE');
      camposDoRelatorio(this);
      // Só um: não há onde encaixar outro embaixo.
      this.setPreviousStatement(true, 'Relatorio');
      this.setStyle('relatorio');
    },
  },
  ls_cabecalho: {
    ajuda: 'Um segundo cabeçalho no começo da mensagem. O que sobra depois dele é a mensagem.',
    init() {
      this.appendDummyInput().appendField('Cabeçalho interno').appendField(texto('id'), 'ID');
      processos(this);
      this.appendStatementInput('PADRAO').setCheck('Elemento').appendField('padrão');
      this.appendDummyInput()
        .appendField('o nível está em')
        .appendField(
          new CampoReferencia(
            (b) => variaveisDoPadrao(lerPadrao(b.getRootBlock(), 'PADRAO')),
            '(nenhuma variável)',
            { ariaTypeName: 'variável do nível' },
          ),
          'CAMPO_NIVEL',
        );
      this.appendStatementInput('NIVEIS').setCheck('Nivel').appendField('níveis');
      this.setStyle('raiz');
    },
  },
  ls_nivel: {
    ajuda: 'Converte o nível escrito no log em severidade.',
    init() {
      this.appendDummyInput()
        .appendField('nível')
        .appendField(exato('nível escrito no log'), 'NIVEL')
        .appendField('é')
        .appendField(lista('severidade', SEVERIDADES), 'SEVERIDADE');
      empilhavel(this, 'Nivel', 'condicao');
    },
  },
  ls_grupo_continuacao: {
    ajuda: 'Junta ao evento anterior as linhas sem cabeçalho interno que casam com um dos trechos.',
    init() {
      this.appendDummyInput()
        .appendField('Agrupamento por continuação')
        .appendField(texto('id'), 'ID');
      processos(this);
      this.appendStatementInput('TRECHOS').setCheck('Trecho').appendField('continua com');
      limites(this);
      this.setStyle('raiz');
    },
  },
  ls_grupo_inicio_fim: {
    ajuda: 'Junta as linhas entre um início e um fim.',
    init() {
      this.appendDummyInput()
        .appendField('Agrupamento por início e fim')
        .appendField(texto('id'), 'ID');
      processos(this);
      this.appendStatementInput('INICIO').setCheck('Trecho').appendField('começa com');
      this.appendStatementInput('FIM').setCheck('Trecho').appendField('termina com');
      limites(this);
      this.setStyle('raiz');
    },
  },
  ls_trecho: {
    ajuda: 'Um padrão que identifica a linha.',
    init() {
      this.appendDummyInput()
        .appendField('trecho que casa com')
        .appendField(lista('casar com', CASAR), 'CASAR');
      this.appendStatementInput('PADRAO').setCheck('Elemento').appendField('padrão');
      empilhavel(this, 'Trecho', 'condicao');
    },
  },
  ls_heartbeat: {
    ajuda: 'Avisa quando os eventos de uma regra param de se repetir.',
    init() {
      this.appendDummyInput()
        .appendField('Heartbeat')
        .appendField(texto('nome'), 'NOME')
        .appendField('id')
        .appendField(texto('id'), 'ID');
      this.appendDummyInput()
        .appendField('vigia a regra')
        .appendField(
          new CampoReferencia((b) => (conjuntoDe(b)?.regras ?? []).map((r) => r.id), '(escolha)', {
            ariaTypeName: 'regra vigiada',
          }),
          'REGRA',
        );
      this.appendDummyInput()
        .appendField('uma série para cada')
        .appendField(
          new CampoVariaveis(
            (b) => {
              const conjunto = conjuntoDe(b);
              const regra = conjunto?.regras.find((r) => r.id === b.getFieldValue('REGRA'));
              return conjunto && regra ? variaveisDaRegra(regra, conjunto) : [];
            },
            '',
            { ariaTypeName: 'variáveis que separam as séries' },
          ),
          'CHAVE',
        );
      this.appendDummyInput()
        .appendField('a cada')
        .appendField(numero('intervalo, em segundos', 60), 'INTERVALO')
        .appendField('segundos, com tolerância de')
        .appendField(numero('tolerância, em segundos', 10), 'TOLERANCIA')
        .appendField('segundos');
      this.appendDummyInput()
        .appendField('severidade da falha')
        .appendField(lista('severidade', SEVERIDADES), 'SEVERIDADE');
      this.setStyle('raiz');
    },
  },
  ls_rajada: {
    ajuda: 'Avisa quando o mesmo evento se repete muitas vezes em pouco tempo.',
    init() {
      this.appendDummyInput().appendField('Rajada').appendField(texto('id'), 'ID');
      this.appendDummyInput()
        .appendField('a partir da severidade')
        .appendField(lista('severidade mínima', SEVERIDADES), 'SEVERIDADE');
      this.appendDummyInput()
        .appendField('ao menos')
        .appendField(numero('mínimo de repetições', 3), 'MINIMO')
        .appendField('vezes em')
        .appendField(numero('janela, em segundos', 5), 'JANELA')
        .appendField('segundos');
      this.setStyle('raiz');
    },
  },
};

let registrados = false;

/** Registra os blocos e os textos no Blockly, uma vez só. */
export function prepararBlocos(): void {
  if (registrados) {
    return;
  }
  registrados = true;
  usarPortugues();
  // Enter abre uma linha nova: o campo é uma lista, uma opção por linha.
  FieldMultilineInput.enterCommits = false;
  Blockly.common.defineBlocks(
    Object.fromEntries(
      Object.entries(BLOCOS).map(([tipo, { ajuda, init }]) => [
        tipo,
        {
          init(this: Blockly.Block) {
            init.call(this);
            this.setTooltip(ajuda);
          },
        },
      ]),
    ),
  );
}

/** Refaz os textos das listas que dependem do resto das regras ou de outro bloco. */
export function atualizarReferencias(workspace: Blockly.Workspace): void {
  for (const bloco of workspace.getAllBlocks(false)) {
    for (const campo of bloco.getFields()) {
      if (campo instanceof CampoReferencia) {
        campo.atualizar();
      }
    }
    if (bloco.type === 'ls_relatorio') {
      camposDoRelatorio(bloco);
    }
  }
}
