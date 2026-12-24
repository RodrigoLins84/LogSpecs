import { blocoDoCaminho, distribuir, explicar, localizar } from './problemas';

describe('problemas de validação', () => {
  it('acha o item do caminho', () => {
    expect(localizar('regras[12].padrao[1].nome')).toEqual({
      tipo: 'regras',
      indice: 12,
      resto: 'padrao[1].nome',
    });
    expect(localizar('rajadas[0]')).toEqual({ tipo: 'rajadas', indice: 0, resto: '' });
    expect(localizar('nome')).toBeUndefined();
    expect(localizar('')).toBeUndefined();
    expect(localizar('outra[0].id')).toBeUndefined();
  });

  it('escolhe o bloco mais específico', () => {
    const lugares = new Map([
      ['raiz', ''],
      ['p1', 'padrao[1]'],
      ['p10', 'padrao[10]'],
      ['dentro', 'padrao[1].itens[0]'],
      ['nivel', 'niveis.a.b'],
    ]);
    const onde = (caminho: string) => blocoDoCaminho(lugares, caminho);
    expect(onde('padrao[1].nome')).toEqual({ bloco: 'p1', campo: 'nome' });
    expect(onde('padrao[10].nome')).toEqual({ bloco: 'p10', campo: 'nome' });
    expect(onde('padrao[1].itens[0].texto')).toEqual({ bloco: 'dentro', campo: 'texto' });
    expect(onde('padrao[1].itens')).toEqual({ bloco: 'p1', campo: 'itens' });
    expect(onde('padrao')).toEqual({ bloco: 'raiz', campo: 'padrao' });
    expect(onde('niveis.a.b')).toEqual({ bloco: 'nivel', campo: '' });
    expect(onde('')).toEqual({ bloco: 'raiz', campo: '' });
    expect(blocoDoCaminho(new Map(), 'id')).toBeUndefined();
  });

  it('diz o campo', () => {
    expect(explicar('processos[0]', 'x')).toBe('Processos: x');
    expect(explicar('', 'x')).toBe('x');
    expect(explicar('constructor', 'x')).toBe('x');
  });

  it('distribui por item e conta só os erros', () => {
    const chaves = {
      regras: [7, 8],
      cabecalhosInternos: [],
      agrupamentos: [],
      heartbeats: [],
      rajadas: [],
    };
    const validacao = distribuir(
      [
        { caminho: 'regras[1].id', codigo: 'ID_REPETIDO', mensagem: 'a', aviso: false },
        { caminho: 'regras[1]', codigo: 'REGRA_ENCOBERTA', mensagem: 'b', aviso: true },
        { caminho: 'nome', codigo: 'SCHEMA', mensagem: 'c', aviso: false },
      ],
      chaves,
    );
    expect(validacao).toMatchObject({ erros: 2, gerais: [{ mensagem: 'c' }] });
    expect('porItem' in validacao && [...validacao.porItem]).toEqual([
      [
        8,
        [
          { caminho: 'id', mensagem: 'a', aviso: false },
          { caminho: '', mensagem: 'b', aviso: true },
        ],
      ],
    ]);
  });
});
