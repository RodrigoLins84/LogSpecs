import { Edicao, igual } from './edicao';
import { ConjuntoRegras, Regra } from './modelo';

const regra = (id: string): Regra => ({
  id,
  nome: id.toUpperCase(),
  categoria: 'X',
  severidade: 'INFO',
  prioridade: 'normal',
  padrao: [{ tipo: 'espaco' }],
});

describe('Edicao', () => {
  let original: ConjuntoRegras;
  let edicao: Edicao;
  const ids = () => edicao.conjunto().regras.map((r) => r.id);

  beforeEach(() => {
    original = {
      versao: '1.0',
      nome: 'teste',
      descricao: 'mantida',
      regras: [regra('a'), regra('b'), regra('c')],
      rajadas: [],
    };
    edicao = new Edicao(3, original, { regras: { b: { x: 5, y: 7 } } });
  });

  it('devolve o conjunto igual, sem criar listas que não existiam', () => {
    expect(edicao.conjunto()).toStrictEqual(original);
    expect(edicao.mudou()).toBe(false);
  });

  it('altera só o item editado', () => {
    const [, b] = edicao.itens('regras');
    const json: Regra = { ...regra('b'), prioridade: 'alta' };
    edicao.alterar(b, { json, problemas: [] });
    expect(edicao.mudou()).toBe(true);
    expect(edicao.conjunto()).toStrictEqual({
      ...original,
      regras: [original.regras[0], json, original.regras[2]],
    });
    edicao.alterar(b, { json: regra('b'), problemas: [] });
    expect(edicao.mudou()).toBe(false);
  });

  it('não conta como mudança mover o bloco, mas guarda a posição', () => {
    const [a] = edicao.itens('regras');
    const antes = edicao.conjunto();
    edicao.alterar(a, { json: regra('a'), problemas: [], posicao: { x: 1, y: 2 } });
    expect(edicao.conjunto()).toBe(antes);
    expect(edicao.mudou()).toBe(false);
    expect(edicao.layout()).toEqual({ regras: { a: { x: 1, y: 2 }, b: { x: 5, y: 7 } } });
  });

  it('conta como mudança um bloco solto, que se perderia ao sair', () => {
    const [a] = edicao.itens('regras');
    edicao.alterar(a, { json: a.json, problemas: [{ bloco: 'x', mensagem: 'solto' }] });
    expect(edicao.mudou()).toBe(true);
  });

  it('muda a ordem, respeitando as pontas', () => {
    const [a, b] = edicao.itens('regras');
    edicao.mover(a, -1);
    expect(ids()).toEqual(['a', 'b', 'c']);
    edicao.mover(b, 1);
    expect(ids()).toEqual(['a', 'c', 'b']);
    expect(edicao.mudou()).toBe(true);
    edicao.mover(b, 1);
    edicao.mover(b, -1);
    expect(edicao.mudou()).toBe(false);
  });

  it('cria com um id livre e exclui', () => {
    edicao.criar('regras', regra('a'));
    const outra = edicao.criar('regras', regra('a'));
    expect(ids()).toEqual(['a', 'b', 'c', 'a_2', 'a_3']);
    edicao.excluir(outra);
    expect(ids()).toEqual(['a', 'b', 'c', 'a_2']);
    const heartbeat = edicao.criar('heartbeats', {
      id: 'h',
      nome: 'h',
      regra: 'a',
      intervaloSegundos: 1,
      toleranciaSegundos: 0,
      severidade: 'ERRO',
    });
    expect(edicao.conjunto().heartbeats).toHaveLength(1);
    edicao.excluir(heartbeat);
    expect('heartbeats' in edicao.conjunto()).toBe(false);
  });

  it('depois de salvar, só conta o que mudou durante a gravação', () => {
    const [a, b] = edicao.itens('regras');
    edicao.excluir(a);
    const enviado = edicao.conjunto();
    edicao.excluir(b);
    edicao.salva(4, enviado);
    expect(edicao.numero()).toBe(4);
    expect(edicao.mudou()).toBe(true);
    const outra = new Edicao(3, original);
    outra.excluir(outra.itens('regras')[0]);
    outra.salva(4, outra.conjunto());
    expect(outra.mudou()).toBe(false);
  });

  it('aceita um layout estragado', () => {
    const layout = { regras: { a: { x: 'z' }, b: null }, outro: 1 } as never;
    expect(new Edicao(1, original, layout).layout()).toEqual({});
  });
});

describe('igual', () => {
  it('ignora a ordem dos campos e respeita a das listas', () => {
    expect(igual({ a: 1, b: [1, { c: null }] }, { b: [1, { c: null }], a: 1 })).toBe(true);
    expect(igual([1, 2], [2, 1])).toBe(false);
    expect(igual({ a: undefined }, { b: undefined })).toBe(false);
    expect(igual([], {})).toBe(false);
    expect(igual(null, {})).toBe(false);
    expect(igual({ a: 1 }, { a: '1' })).toBe(false);
  });
});
