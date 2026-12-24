import { Versao } from '../../api/models';

export interface Opcao {
  valor: string;
  nome: string;
}

interface ItemDasRegras {
  id: string;
  nome?: string;
  categoria?: string;
}

/** Nomes legíveis dos itens das regras usadas na análise. O que não tiver nome aparece pelo id. */
export class Nomes {
  private readonly regras: Map<string, string>;
  private readonly heartbeats: Map<string, string>;
  readonly categorias: Opcao[];

  constructor(versao?: Versao) {
    const conteudo = (versao?.regras ?? {}) as {
      regras?: ItemDasRegras[];
      heartbeats?: ItemDasRegras[];
    };
    this.regras = porId(conteudo.regras);
    this.heartbeats = porId(conteudo.heartbeats);
    this.categorias = [...new Set((conteudo.regras ?? []).map((r) => r.categoria ?? ''))]
      .filter((c) => c)
      .sort()
      .map((c) => ({ valor: c, nome: c }));
  }

  regra(id: string): string {
    return this.regras.get(id) ?? id;
  }

  heartbeat(id: string): string {
    return this.heartbeats.get(id) ?? id;
  }
}

function porId(itens: ItemDasRegras[] = []): Map<string, string> {
  return new Map(itens.map((i) => [i.id, i.nome ?? i.id]));
}

const FALHAS: Record<string, string> = {
  interrupcao: 'Interrupção',
  atraso_no_inicio: 'Atraso no início',
  nao_voltou: 'Parou e não voltou',
  nunca_ocorreu: 'Nunca ocorreu',
};

export function tipoDeFalha(tipo: string): string {
  return FALHAS[tipo] ?? tipo;
}
