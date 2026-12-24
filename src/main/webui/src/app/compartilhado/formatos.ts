const NUMERO = new Intl.NumberFormat('pt-BR');
const DECIMAL = new Intl.NumberFormat('pt-BR', { maximumFractionDigits: 1 });
const INSTANTE = new Intl.DateTimeFormat('pt-BR', { dateStyle: 'short', timeStyle: 'short' });

export function numero(valor: number): string {
  return NUMERO.format(valor);
}

/** "1 evento", "2 eventos". */
export function quantidade(valor: number, singular: string, plural: string): string {
  return `${numero(valor)} ${valor === 1 ? singular : plural}`;
}

/**
 * Horário do log, na hora local do equipamento. É só texto: passar por `Date` aplicaria o fuso e o horário de verão do
 * navegador.
 */
export function horarioDoLog(valor: string): string {
  const partes = /^(\d{4})-(\d\d)-(\d\d)T(\d\d:\d\d:\d\d(?:\.\d+)?)$/.exec(valor);
  return partes ? `${partes[3]}/${partes[2]}/${partes[1]} ${partes[4]}` : valor;
}

/** Sem repetir a data quando o período cabe em um dia, nem o horário quando é um só. */
export function periodoDoLog(de: string, ate: string): string {
  const [inicio, fim] = [horarioDoLog(de), horarioDoLog(ate)];
  if (inicio === fim) {
    return inicio;
  }
  return inicio.slice(0, 10) === fim.slice(0, 10)
    ? `${inicio} a ${fim.slice(11)}`
    : `${inicio} a ${fim}`;
}

/** Momento do sistema, no fuso do navegador. */
export function instante(valor: string): string {
  return INSTANTE.format(new Date(valor));
}

/** Milissegundos em uma escala própria do log, para medir distâncias. Trata o horário como UTC, que não tem saltos. */
export function posicaoNoTempo(horario: string): number {
  return Date.parse(`${horario}Z`);
}

export function duracao(segundos: number): string {
  const partes: string[] = [];
  let resto = Math.round(segundos);
  for (const [tamanho, nome] of [
    [86_400, 'd'],
    [3_600, 'h'],
    [60, 'min'],
    [1, 's'],
  ] as const) {
    const valor = Math.floor(resto / tamanho);
    resto -= valor * tamanho;
    if (valor > 0) {
      partes.push(`${numero(valor)} ${nome}`);
    }
  }
  return partes.slice(0, 2).join(' ') || '0 s';
}

export function tamanho(bytes: number): string {
  const unidades = ['B', 'KB', 'MB', 'GB'];
  let valor = bytes;
  let i = 0;
  while (valor >= 1024 && i < unidades.length - 1) {
    valor /= 1024;
    i++;
  }
  return `${DECIMAL.format(valor)} ${unidades[i]}`;
}

/** `Date` do seletor de datas em AAAA-MM-DD. O `toISOString` poderia mudar o dia. */
export function dataIso(data: Date): string {
  const dois = (n: number) => String(n).padStart(2, '0');
  const ano = String(data.getFullYear()).padStart(4, '0');
  return `${ano}-${dois(data.getMonth() + 1)}-${dois(data.getDate())}`;
}

export function campos(valores: Record<string, string>): string {
  return Object.entries(valores)
    .map(([nome, valor]) => `${nome}: ${valor}`)
    .join(', ');
}
