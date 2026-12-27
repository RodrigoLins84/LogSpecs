import exemplo from '../../../../../../../examples/orangepi.regras.json';
import { TEXTOS } from './modelos';

describe('modelos prontos de agrupamento', () => {
  const pronto = (botao: string) => TEXTOS.agrupamentos.criar.find((c) => c.botao === botao)?.json;

  it('são os do conjunto de exemplo', () => {
    const [java, kernel] = exemplo.agrupamentos;
    // O processo muda de um programa para outro: quem cria escolhe.
    expect(pronto('Stack trace Java')).toEqual({ ...java, processos: [] });
    expect(pronto('Falha do kernel')).toEqual(kernel);
  });
});
