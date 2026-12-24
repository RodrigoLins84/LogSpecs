import { Severidade } from '../../api/models';

/** Filtros da aba Eventos. Os horários são texto, como no log, sem fuso. */
export interface Filtro {
  severidade: Severidade[];
  regra: string | null;
  categoria: string | null;
  processo: string;
  de: string;
  ate: string;
  texto: string;
  naoReconhecidos: boolean;
}

export const SEM_FILTRO: Filtro = {
  severidade: [],
  regra: null,
  categoria: null,
  processo: '',
  de: '',
  ate: '',
  texto: '',
  naoReconhecidos: false,
};

/** Só o que filtra, para a consulta. */
export function parametros(filtro: Filtro) {
  return {
    severidade: filtro.severidade.length ? filtro.severidade : undefined,
    regra: filtro.regra ?? undefined,
    categoria: filtro.categoria ?? undefined,
    processo: filtro.processo.trim() || undefined,
    de: filtro.de || undefined,
    ate: filtro.ate || undefined,
    texto: filtro.texto || undefined,
    naoReconhecidos: filtro.naoReconhecidos || undefined,
  };
}

export function filtrando(filtro: Filtro): boolean {
  return Object.values(parametros(filtro)).some((v) => v !== undefined);
}
