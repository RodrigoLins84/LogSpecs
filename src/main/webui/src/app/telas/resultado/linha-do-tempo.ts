import { Falha, LinhaDoTempo, Serie } from '../../api/models';
import { posicaoNoTempo } from '../../compartilhado/formatos';

/** Largura do desenho, em unidades do SVG. */
export const LARGURA = 1000;
/** Uma falha de segundos em um log de meses não pode sumir. */
const MENOR_FALHA = 4;

export interface Trecho {
  x: number;
  largura: number;
}

export interface TrechoDeFalha extends Trecho {
  falha: Falha;
}

export interface Faixa {
  chave: Record<string, string>;
  /** Da primeira à última ocorrência. Ausente se nunca ocorreu. */
  normal?: Trecho;
  ocorrencias: number;
  falhas: TrechoDeFalha[];
}

export class Escala {
  private readonly inicio: number;
  private readonly duracao: number;

  constructor(inicioLog: string, fimLog: string) {
    this.inicio = posicaoNoTempo(inicioLog);
    this.duracao = Math.max(0, posicaoNoTempo(fimLog) - this.inicio);
  }

  trecho(de: string, ate: string, menor: number): Trecho {
    const [a, b] = [this.x(de), this.x(ate)];
    const largura = Math.min(LARGURA, Math.max(b - a, menor));
    // Perto do fim, o trecho mínimo cresce para a esquerda.
    return { x: Math.min(a, LARGURA - largura), largura };
  }

  /** Horários a distâncias iguais, do começo ao fim, para o eixo. */
  marcas(quantas: number): string[] {
    if (this.duracao === 0) {
      return [this.horario(0)];
    }
    return Array.from({ length: quantas }, (_, i) =>
      this.horario((this.duracao * i) / (quantas - 1)),
    );
  }

  private x(horario: string): number {
    if (this.duracao === 0) {
      return 0;
    }
    const fracao = (posicaoNoTempo(horario) - this.inicio) / this.duracao;
    return LARGURA * Math.min(1, Math.max(0, fracao));
  }

  private horario(distancia: number): string {
    return new Date(this.inicio + distancia).toISOString().slice(0, 19);
  }
}

/** Uma faixa por série, com as que falharam primeiro. `nunca_ocorreu` não tem série, mas tem faixa. */
export function faixas(escala: Escala, heartbeat: LinhaDoTempo['heartbeats'][number]): Faixa[] {
  const porChave = new Map<string, Faixa>();
  for (const serie of heartbeat.series) {
    porChave.set(identidade(serie.chave), faixa(escala, serie));
  }
  for (const falha of heartbeat.falhas) {
    const id = identidade(falha.chave);
    const daSerie = porChave.get(id) ?? { chave: falha.chave, ocorrencias: 0, falhas: [] };
    daSerie.falhas.push({ ...escala.trecho(falha.de, falha.ate, MENOR_FALHA), falha });
    porChave.set(id, daSerie);
  }
  const todas = [...porChave.values()];
  return [...todas.filter((f) => f.falhas.length > 0), ...todas.filter((f) => !f.falhas.length)];
}

function faixa(escala: Escala, serie: Serie): Faixa {
  return {
    chave: serie.chave,
    normal: escala.trecho(serie.primeira, serie.ultima, 1),
    ocorrencias: serie.ocorrencias,
    falhas: [],
  };
}

/** A ordem dos campos em um objeto não faz parte da chave. */
function identidade(chave: Record<string, string>): string {
  return JSON.stringify(Object.entries(chave).sort(([a], [b]) => (a < b ? -1 : 1)));
}
