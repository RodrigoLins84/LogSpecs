import { Destaque, EventoTestado, Teste } from '../../../api/models';
import { dividir, Trecho } from './trechos';

const CORES = 6;

export interface LinhaMostrada {
  numero: number;
  trechos: (Trecho & { cor?: string })[];
}

export interface Campo {
  nome: string;
  valor: string;
  /** Classe da cor. Falta se o valor não está em nenhuma linha. */
  cor?: string;
}

/** Um evento do teste, ou linhas que ficaram fora de qualquer evento. */
export interface Bloco {
  chave: string;
  linhas: LinhaMostrada[];
  campos: Campo[];
  evento?: EventoTestado;
}

/** Se a regra em teste casa mas perdeu para outra, interessa o que ela extrairia. */
const extraido = (evento: EventoTestado) => evento.regraTestada ?? evento;

/** Agrupa as linhas por evento, na ordem do log. Nenhuma linha some: as sem cabeçalho vêm em um bloco próprio. */
export function agrupar({ linhas, eventos }: Teste): Bloco[] {
  const textos = new Map(linhas.map((l) => [l.numero, l.texto]));
  const usadas = new Set(eventos.flatMap((e) => e.linhas));
  const soltas = linhas.filter((l) => !usadas.has(l.numero)).map((l) => l.numero);
  // A mesma variável tem a mesma cor em todos os eventos.
  const nomes = [...new Set(eventos.flatMap((e) => extraido(e).destaques.map((d) => d.campo)))];
  const cor = (campo: string) => {
    const i = nomes.indexOf(campo);
    return i < 0 ? undefined : `cor-${i % CORES}`;
  };
  const mostrar = (numeros: number[], destaques: Destaque[] = []) =>
    numeros.map((numero) => ({
      numero,
      trechos: dividir(
        textos.get(numero) ?? '',
        destaques.filter((d) => d.linha === numero),
      ).map((t) => (t.campo ? { ...t, cor: cor(t.campo) } : t)),
    }));
  return [
    ...(soltas.length ? [{ chave: 'soltas', linhas: mostrar(soltas), campos: [] }] : []),
    ...eventos.map((evento) => ({
      chave: String(evento.linhas[0]),
      linhas: mostrar(evento.linhas, extraido(evento).destaques),
      campos: Object.entries(extraido(evento).campos).map(([nome, valor]) => ({
        nome,
        valor,
        cor: cor(nome),
      })),
      evento,
    })),
  ];
}
