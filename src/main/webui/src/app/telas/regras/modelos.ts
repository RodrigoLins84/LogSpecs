import { Agrupamento, Item, Itens, TipoItem } from './modelo';

interface Criacao<T extends Item = Item> {
  botao: string;
  json: T;
}

const agrupamento = (json: Pick<Agrupamento, 'id' | 'modo'>, trechos: object): Agrupamento => ({
  processos: [],
  maxLinhas: 500,
  intervaloMaxSegundos: 2,
  ...json,
  ...trechos,
});

/** Iguais aos do conjunto de exemplo, que o servidor usa ao montar um grupo. O teste confere. */
const STACK_TRACE_JAVA = agrupamento(
  { id: 'stack_trace_java', modo: 'continuacao' },
  {
    continuacao: [
      { casar: 'inicio', padrao: [{ tipo: 'espaco' }, { tipo: 'fixo', texto: 'at ' }] },
      {
        casar: 'inicio',
        padrao: [
          { tipo: 'espaco' },
          { tipo: 'fixo', texto: '... ' },
          { tipo: 'variavel', nome: 'omitidas', formato: 'inteiro' },
          { tipo: 'fixo', texto: ' more' },
        ],
      },
      {
        casar: 'inicio',
        padrao: [
          { tipo: 'fixo', texto: 'Caused by: ' },
          { tipo: 'variavel', nome: 'causa', formato: 'classe_java' },
        ],
      },
      {
        casar: 'inicio',
        padrao: [{ tipo: 'variavel', nome: 'excecao', formato: 'classe_java' }],
      },
    ],
  },
);
const FALHA_DO_KERNEL = agrupamento(
  { id: 'falha_kernel', modo: 'inicio_fim' },
  {
    processos: ['kernel'],
    inicio: [
      {
        casar: 'contem',
        padrao: [
          {
            tipo: 'um_de',
            valores: [
              'Kernel panic - not syncing',
              'Unable to handle kernel',
              'kernel BUG at',
              'WARNING: CPU:',
            ],
          },
        ],
      },
    ],
    fim: [
      {
        casar: 'contem',
        padrao: [{ tipo: 'um_de', valores: ['---[ end Kernel panic', '---[ end trace'] }],
      },
    ],
    maxLinhas: 300,
    intervaloMaxSegundos: 10,
  },
);

/** Nome de cada tipo de item na tela, e o ponto de partida de um item novo. */
export const TEXTOS: {
  [T in TipoItem]: { aba: string; vazio: string; criar: Criacao<Itens[T]>[] };
} = {
  regras: {
    aba: 'Regras',
    vazio: 'Nenhuma regra ainda. Sem regras, todas as linhas ficam como não reconhecidas.',
    criar: [
      {
        botao: 'Nova regra',
        json: {
          id: 'nova_regra',
          nome: 'Nova regra',
          categoria: 'APLICACAO',
          severidade: 'DO_NIVEL',
          prioridade: 'normal',
          padrao: [],
        },
      },
    ],
  },
  cabecalhosInternos: {
    aba: 'Cabeçalhos internos',
    vazio: 'Nenhum cabeçalho interno ainda.',
    criar: [{ botao: 'Novo cabeçalho', json: { id: 'novo_cabecalho', processos: [], padrao: [] } }],
  },
  agrupamentos: {
    aba: 'Agrupamentos',
    vazio: 'Nenhum agrupamento ainda.',
    criar: [
      {
        botao: 'Nova continuação',
        json: agrupamento({ id: 'nova_continuacao', modo: 'continuacao' }, { continuacao: [] }),
      },
      {
        botao: 'Novo início e fim',
        json: agrupamento({ id: 'novo_inicio_fim', modo: 'inicio_fim' }, { inicio: [], fim: [] }),
      },
      { botao: 'Stack trace Java', json: STACK_TRACE_JAVA },
      { botao: 'Falha do kernel', json: FALHA_DO_KERNEL },
    ],
  },
  heartbeats: {
    aba: 'Heartbeats',
    vazio: 'Nenhum heartbeat ainda.',
    criar: [
      {
        botao: 'Novo heartbeat',
        json: {
          id: 'novo_heartbeat',
          nome: 'Novo heartbeat',
          regra: '',
          intervaloSegundos: 60,
          toleranciaSegundos: 10,
          severidade: 'ERRO',
        },
      },
    ],
  },
  rajadas: {
    aba: 'Rajadas',
    vazio: 'Nenhuma rajada ainda.',
    criar: [
      {
        botao: 'Nova rajada',
        json: { id: 'nova_rajada', severidadeMinima: 'ERRO', janelaSegundos: 5, minimo: 3 },
      },
    ],
  },
};
