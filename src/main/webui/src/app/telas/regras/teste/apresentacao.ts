import { EventoTestado, Teste } from '../../../api/models';

export interface LinhaMostrada {
  numero: number;
  texto: string;
}

/** Um evento do teste, ou linhas que ficaram fora de qualquer evento. */
export interface Bloco {
  chave: string;
  linhas: LinhaMostrada[];
  evento?: EventoTestado;
}

/** Agrupa as linhas por evento, na ordem do log. Nenhuma linha some: as sem cabeçalho vêm em um bloco próprio. */
export function agrupar({ linhas, eventos }: Teste): Bloco[] {
  const textos = new Map(linhas.map((l) => [l.numero, l]));
  const usadas = new Set(eventos.flatMap((e) => e.linhas));
  const soltas = linhas.filter((l) => !usadas.has(l.numero));
  return [
    ...(soltas.length ? [{ chave: 'soltas', linhas: soltas }] : []),
    ...eventos.map((evento) => ({
      chave: String(evento.linhas[0]),
      linhas: evento.linhas.flatMap((n) => textos.get(n) ?? []),
      evento,
    })),
  ];
}
