/** Abaixo disto, o modelo pode não respeitar a saída estruturada, usada para sugerir regras. */
const MINIMO_EM_BILHOES = 7;

/**
 * Parâmetros do modelo, em bilhões, pelo que o nome diz: "gemma-4-12b", "gemma-4-e4b", "gemma-3-270m". Em
 * "26b-a4b", vale o primeiro: o segundo é a parte ativa.
 */
export function bilhoesDeParametros(nome: string): number | undefined {
  const achado = /(?:^|[^a-z0-9.])e?(\d+(?:\.\d+)?)([bm])(?![a-z0-9])/i.exec(nome);
  if (!achado) {
    return undefined;
  }
  return achado[2].toLowerCase() === 'm' ? Number(achado[1]) / 1000 : Number(achado[1]);
}

export function pequeno(nome: string): boolean {
  const bilhoes = bilhoesDeParametros(nome);
  return bilhoes !== undefined && bilhoes < MINIMO_EM_BILHOES;
}
