import {
  campos,
  dataIso,
  duracao,
  horarioDoLog,
  periodoDoLog,
  posicaoNoTempo,
  quantidade,
  tamanho,
} from './formatos';

describe('formatos', () => {
  it('mostra o horário do log como foi gravado, sem fuso', () => {
    expect(horarioDoLog('2026-09-07T21:40:01')).toBe('07/09/2026 21:40:01');
    // Meia-noite que não existiu em São Paulo, por causa do horário de verão.
    expect(horarioDoLog('2018-11-04T00:30:00')).toBe('04/11/2018 00:30:00');
  });

  it('só repete a data do período quando ela muda', () => {
    expect(periodoDoLog('2026-09-07T21:40:01', '2026-09-07T22:09:59')).toBe(
      '07/09/2026 21:40:01 a 22:09:59',
    );
    expect(periodoDoLog('2026-12-31T23:00:00', '2027-01-01T01:00:00')).toBe(
      '31/12/2026 23:00:00 a 01/01/2027 01:00:00',
    );
  });

  it('mostra um horário só quando o período não tem duração', () => {
    expect(periodoDoLog('2026-09-07T21:40:01', '2026-09-07T21:40:01')).toBe('07/09/2026 21:40:01');
  });

  it('mede distâncias sem saltos de horário de verão', () => {
    expect(posicaoNoTempo('2018-11-04T01:00:00') - posicaoNoTempo('2018-11-03T23:00:00')).toBe(
      2 * 3_600_000,
    );
  });

  it.each([
    [0, '0 s'],
    [59, '59 s'],
    [301, '5 min 1 s'],
    [3600, '1 h'],
    [90_061, '1 d 1 h'],
  ])('duração de %i segundos', (segundos, texto) => expect(duracao(segundos)).toBe(texto));

  it.each([
    [0, '0 B'],
    [1536, '1,5 KB'],
    [200 * 1024 * 1024, '200 MB'],
  ])('tamanho de %i bytes', (bytes, texto) => expect(tamanho(bytes)).toBe(texto));

  it('usa o dia local da data escolhida', () => {
    expect(dataIso(new Date(2026, 8, 7, 23, 59))).toBe('2026-09-07');
    expect(dataIso(new Date(2026, 8, 7, 0, 0))).toBe('2026-09-07');
  });

  it('escreve quantidades e campos', () => {
    expect(quantidade(1, 'evento', 'eventos')).toBe('1 evento');
    expect(quantidade(1234, 'evento', 'eventos')).toBe('1.234 eventos');
    expect(campos({ host: 'h', pino: '13' })).toBe('host: h, pino: 13');
  });
});
