/**
 * Contas com os horários do log, que são só texto e sem fuso. As contas tratam o horário como UTC, que não tem saltos
 * de horário de verão.
 */

/** Os dois extremos entram. Sempre com os segundos: `AAAA-MM-DDTHH:MM:SS`. */
export interface Periodo {
  de: string;
  ate: string;
}

const SEGUNDOS_POR_PAGINA = 24 * 60 * 60;

/** O navegador omite os segundos quando são zero. Indefinido se não for um horário que existe. */
export function normalizar(valor: string | undefined | null): string | undefined {
  const partes = /^(\d{4}-\d\d-\d\dT\d\d:\d\d)(:\d\d)?$/.exec(valor ?? '');
  if (!partes) {
    return undefined;
  }
  const horario = partes[1] + (partes[2] ?? ':00');
  const instante = Date.parse(`${horario}Z`);
  // O Date transforma 31 de fevereiro em março.
  return !Number.isNaN(instante) && texto(instante) === horario ? horario : undefined;
}

export function diaDe(horario: string): Periodo {
  const dia = horario.slice(0, 10);
  return { de: `${dia}T00:00:00`, ate: `${dia}T23:59:59` };
}

/** Quantas páginas de até 24 horas há no período. */
export function quantasPaginas({ de, ate }: Periodo): number {
  return Math.floor(Math.max(0, segundos(ate) - segundos(de)) / SEGUNDOS_POR_PAGINA) + 1;
}

/** @param pagina a partir de 1 */
export function paginaDoPeriodo(periodo: Periodo, pagina: number): Periodo {
  const inicio = segundos(periodo.de) + (pagina - 1) * SEGUNDOS_POR_PAGINA;
  const fim = Math.min(inicio + SEGUNDOS_POR_PAGINA - 1, segundos(periodo.ate));
  return { de: texto(inicio * 1000), ate: texto(fim * 1000) };
}

/** Para a API: o fim abrange o segundo inteiro, porque os logs em formato ISO têm frações. */
export function paraConsulta({ de, ate }: Periodo): Periodo {
  return { de, ate: `${ate}.999999` };
}

function segundos(horario: string): number {
  return Date.parse(`${horario}Z`) / 1000;
}

function texto(instante: number): string {
  return new Date(instante).toISOString().slice(0, 19);
}
