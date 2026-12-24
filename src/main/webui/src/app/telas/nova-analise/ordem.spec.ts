import { acrescentar, MAXIMO_POR_ARQUIVO, mover } from './ordem';

function arquivo(nome: string, lastModified: number, size = 1): File {
  return Object.defineProperty(new File(['x'], nome, { lastModified }), 'size', { value: size });
}

const nomes = (arquivos: File[]) => arquivos.map((a) => a.name);

describe('ordem dos arquivos', () => {
  const [antigo, meio, novo] = [arquivo('c', 1), arquivo('b', 2), arquivo('a', 3)];

  it('põe os escolhidos do mais antigo para o mais novo', () => {
    expect(nomes(acrescentar([], [novo, antigo, meio]).arquivos)).toEqual(['c', 'b', 'a']);
  });

  it('não desfaz a ordem que o usuário ajustou', () => {
    expect(nomes(acrescentar([novo, meio], [antigo]).arquivos)).toEqual(['a', 'b', 'c']);
  });

  it('recusa repetidos e grandes demais, com o motivo', () => {
    const grande = arquivo('grande.log', 4, MAXIMO_POR_ARQUIVO + 1);
    const escolha = acrescentar([antigo], [arquivo('c', 1), grande]);
    expect(nomes(escolha.arquivos)).toEqual(['c']);
    expect(escolha.recusas[0]).toContain('já está na lista');
    expect(escolha.recusas[1]).toContain('200 MB');
  });

  it('move sem passar das pontas', () => {
    expect(nomes(mover([antigo, meio, novo], 2, 0))).toEqual(['a', 'c', 'b']);
    expect(nomes(mover([antigo, meio], 0, -1))).toEqual(['c', 'b']);
    expect(nomes(mover([antigo, meio], 1, 2))).toEqual(['c', 'b']);
  });
});
