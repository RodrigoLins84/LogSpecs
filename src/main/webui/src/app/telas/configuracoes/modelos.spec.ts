import { bilhoesDeParametros, pequeno } from './modelos';

describe('tamanho do modelo pelo nome', () => {
  it.each([
    ['google/gemma-4-12b', 12],
    ['google/gemma-4-26b-a4b-qat', 26],
    ['google/gemma-4-e4b', 4],
    ['qwen2.5-1.5b-instruct', 1.5],
    ['Llama-3.1-8B-Instruct', 8],
    ['gemma-3-270m', 0.27],
    ['mixtral-8x7b', undefined],
    ['gpt-oss', undefined],
  ])('%s: %s', (nome, esperado) => expect(bilhoesDeParametros(nome)).toBe(esperado));

  it('só avisa quando o nome diz que é pequeno', () => {
    expect(['a-6.9b', 'a-7b', 'a'].map(pequeno)).toEqual([true, false, false]);
  });
});
