import { dividir } from './trechos';

const destaque = (texto: string, valor: string, campo: string) => ({
  campo,
  inicio: texto.indexOf(valor),
  fim: texto.indexOf(valor) + valor.length,
});

describe('dividir', () => {
  it('separa cada variável, em qualquer ordem, com acento e emoji antes', () => {
    const texto = 'ação 🚀 lendo 48 para pino 13';
    expect(dividir(texto, [destaque(texto, '13', 'pino'), destaque(texto, '48', 'valor')])).toEqual(
      [
        { texto: 'ação 🚀 lendo ' },
        { texto: '48', campo: 'valor' },
        { texto: ' para pino ' },
        { texto: '13', campo: 'pino' },
      ],
    );
  });

  it('nunca perde nem repete texto', () => {
    const texto = 'abcdef';
    const d = (inicio: number, fim: number) => ({ campo: 'x', inicio, fim });
    for (const destaques of [[], [d(0, 6)], [d(0, 3), d(2, 5)], [d(2, 2)], [d(4, 9)]]) {
      const trechos = dividir(texto, destaques);
      expect(trechos.map((t) => t.texto).join('')).toBe(texto);
    }
    expect(dividir('', [])).toEqual([]);
  });
});
