/**
 * Lista em um campo de texto, separada por vírgula. Uma barra invertida protege o que faz parte do valor: vírgula,
 * barra e espaço nas pontas.
 */
export function listaParaTexto(valores: readonly string[]): string {
  return valores.map((v) => v.replace(/[\\,]/g, '\\$&').replace(/^\s|\s$/g, '\\$&')).join(', ');
}

export function textoParaLista(texto: string): string[] {
  const valores: string[] = [];
  let atual = '';
  /** Até onde `atual` não pode ser aparado: o último caractere protegido faz parte do valor. */
  let protegido = 0;
  const fechar = () => {
    const valor = atual.slice(0, protegido) + atual.slice(protegido).trimEnd();
    if (valor) {
      valores.push(valor);
    }
    atual = '';
    protegido = 0;
  };
  for (let i = 0; i < texto.length; i++) {
    const c = texto[i];
    if (c === '\\' && i + 1 < texto.length && /[\\,\s]/.test(texto[i + 1])) {
      atual += texto[++i];
      protegido = atual.length;
    } else if (c === ',') {
      fechar();
    } else if (atual || !/\s/.test(c)) {
      atual += c;
    }
  }
  fechar();
  return valores;
}
