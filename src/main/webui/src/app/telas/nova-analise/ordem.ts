import { tamanho } from '../../compartilhado/formatos';

export const MAXIMO_POR_ARQUIVO = 200 * 1024 * 1024;
export const MAXIMO_POR_ENVIO = 1024 * 1024 * 1024;

export interface Escolha {
  arquivos: File[];
  recusas: string[];
}

/** Junta os novos ao fim, do mais antigo para o mais novo. A ordem que o usuário já ajustou não muda. */
export function acrescentar(atuais: File[], novos: File[]): Escolha {
  const arquivos = [...atuais];
  const recusas: string[] = [];
  for (const novo of [...novos].sort((a, b) => a.lastModified - b.lastModified)) {
    if (arquivos.some((a) => igual(a, novo))) {
      recusas.push(`${novo.name} já está na lista.`);
    } else if (novo.size > MAXIMO_POR_ARQUIVO) {
      recusas.push(`${novo.name} tem ${tamanho(novo.size)}. O limite é 200 MB por arquivo.`);
    } else {
      arquivos.push(novo);
    }
  }
  return { arquivos, recusas };
}

export function mover(arquivos: File[], de: number, para: number): File[] {
  if (para < 0 || para >= arquivos.length) {
    return arquivos;
  }
  const novos = [...arquivos];
  novos.splice(para, 0, ...novos.splice(de, 1));
  return novos;
}

export function tamanhoTotal(arquivos: File[]): number {
  return arquivos.reduce((soma, a) => soma + a.size, 0);
}

function igual(a: File, b: File): boolean {
  return a.name === b.name && a.size === b.size && a.lastModified === b.lastModified;
}
