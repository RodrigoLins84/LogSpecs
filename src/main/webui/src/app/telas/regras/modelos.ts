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
