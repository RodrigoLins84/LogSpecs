import {
  diaDe,
  normalizar,
  paginaDoPeriodo,
  paraConsulta,
  Periodo,
  quantasPaginas,
} from './periodo';

describe('periodo', () => {
  it('completa os segundos e recusa o que não é um horário', () => {
    expect(normalizar('2026-12-29T10:15')).toBe('2026-12-29T10:15:00');
    expect(normalizar('2026-12-29T10:15:02')).toBe('2026-12-29T10:15:02');
    for (const invalido of [undefined, '', 'ontem', '2026-02-31T00:00:00', '2026-12-29T25:00:00']) {
      expect(normalizar(invalido)).toBeUndefined();
    }
  });

  it('o dia vai do primeiro ao último segundo', () => {
    const dia = diaDe('2026-12-29T10:15:02.123456');
    expect(dia).toEqual({ de: '2026-12-29T00:00:00', ate: '2026-12-29T23:59:59' });
    expect(quantasPaginas(dia)).toBe(1);
    expect(paraConsulta(dia).ate).toBe('2026-12-29T23:59:59.999999');
  });

  it('divide um período longo em páginas de 24 horas, sem buraco nem repetição', () => {
    const periodo: Periodo = { de: '2026-12-30T10:00:00', ate: '2027-01-02T09:30:00' };
    expect(quantasPaginas(periodo)).toBe(3);
    expect([1, 2, 3].map((p) => paginaDoPeriodo(periodo, p))).toEqual([
      { de: '2026-12-30T10:00:00', ate: '2026-12-31T09:59:59' },
      { de: '2026-12-31T10:00:00', ate: '2027-01-01T09:59:59' },
      { de: '2027-01-01T10:00:00', ate: '2027-01-02T09:30:00' },
    ]);
  });

  it('24 horas e 1 segundo ocupam duas páginas; um instante, uma', () => {
    const inicio = '2026-12-29T00:00:00';
    expect(quantasPaginas({ de: inicio, ate: '2026-12-30T00:00:00' })).toBe(2);
    expect(quantasPaginas({ de: inicio, ate: inicio })).toBe(1);
  });
});
