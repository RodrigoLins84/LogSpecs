import { Falha, HeartbeatObservado } from '../../api/models';
import { Escala, faixas } from './linha-do-tempo';

const as = (hora: string) => `2026-09-07T${hora}`;

function falha(chave: Record<string, string>, de: string, ate: string): Falha {
  return {
    tipo: 'interrupcao',
    chave,
    de: as(de),
    ate: as(ate),
    segundos: 0,
    ocorrenciasPerdidas: 1,
    logSemLinhas: false,
  };
}

const HEARTBEAT: HeartbeatObservado = {
  id: 'hb',
  nome: 'Teste',
  regra: 'r',
  severidade: 'ERRO',
  intervaloSegundos: 10,
  toleranciaSegundos: 5,
  series: [
    { chave: { host: 'a' }, ocorrencias: 9, primeira: as('10:00:00'), ultima: as('20:00:00') },
    {
      chave: { host: 'b', pino: '1' },
      ocorrencias: 5,
      primeira: as('12:00:00'),
      ultima: as('15:00:00'),
    },
  ],
  falhas: [],
};

describe('linha do tempo', () => {
  const escala = new Escala(as('10:00:00'), as('20:00:00'));

  it('põe a falha na faixa da série, com qualquer ordem dos campos, e antes das normais', () => {
    const [comFalha, normal] = faixas(escala, {
      ...HEARTBEAT,
      falhas: [falha({ pino: '1', host: 'b' }, '13:00:00', '14:00:00')],
    });
    expect(comFalha.chave).toEqual({ host: 'b', pino: '1' });
    expect(comFalha.normal).toEqual({ x: 200, largura: 300 });
    expect(comFalha.falhas[0]).toMatchObject({ x: 300, largura: 100 });
    expect(normal).toMatchObject({ normal: { x: 0, largura: 1000 }, falhas: [] });
  });

  it('mostra uma faixa para o heartbeat que nunca ocorreu', () => {
    const [unica] = faixas(escala, {
      ...HEARTBEAT,
      series: [],
      falhas: [falha({}, '10:00:00', '20:00:00')],
    });
    expect(unica.normal).toBeUndefined();
    expect(unica.falhas[0]).toMatchObject({ x: 0, largura: 1000 });
  });

  it('não deixa uma falha curta sumir nem sair do desenho', () => {
    expect(escala.trecho(as('12:00:00'), as('12:00:01'), 4)).toEqual({ x: 200, largura: 4 });
    expect(escala.trecho(as('19:59:59'), as('20:00:00'), 4)).toEqual({ x: 996, largura: 4 });
  });

  it('marca o eixo do começo ao fim', () => {
    expect(escala.marcas(3)).toEqual([as('10:00:00'), as('15:00:00'), as('20:00:00')]);
  });

  it('aceita um log de um instante só', () => {
    const instante = new Escala(as('10:00:00'), as('10:00:00'));
    expect(instante.trecho(as('10:00:00'), as('10:00:00'), 1)).toEqual({ x: 0, largura: 1 });
    expect(instante.marcas(5)).toEqual([as('10:00:00')]);
  });
});
