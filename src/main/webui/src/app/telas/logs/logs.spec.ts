import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { ResumoDoLog } from '../../api/models';
import { Logs } from './logs';

const LOG: ResumoDoLog = {
  log: {
    id: 'l1',
    nome: 'syslog_atanasio',
    maquina: 'orangepi',
    caminho: '/var/log/syslog',
    tipo: { id: 't1', nome: 'Placas' },
    criadoEm: '2026-12-29T12:00:00Z',
  },
  linhas: { total: 0, naoProcessadas: 0, processadas: 0, semRegra: 0 },
};

describe('Logs', () => {
  async function abrir(logs: ResumoDoLog[]): Promise<HTMLElement> {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    const tela = TestBed.createComponent(Logs);
    tela.detectChanges();
    TestBed.inject(HttpTestingController).expectOne('/api/logs/resumo').flush(logs);
    await tela.whenStable();
    tela.detectChanges();
    return tela.nativeElement as HTMLElement;
  }

  it('mostra o período e as linhas em cada situação', async () => {
    const raiz = await abrir([
      {
        log: { ...LOG.log, ultimoRecebimento: '2026-12-29T12:00:00Z' },
        periodo: { inicio: '2026-12-01T10:00:00', fim: '2026-12-29T09:00:00' },
        linhas: { total: 1503, naoProcessadas: 3, processadas: 1500, semRegra: 0 },
      },
    ]);
    const linha = raiz.querySelector('tbody tr');
    expect(linha?.querySelector('a')?.getAttribute('href')).toBe('/logs/l1');
    expect(linha?.textContent).toContain('01/12/2026 10:00:00 a 29/12/2026 09:00:00');
    expect(linha?.textContent).toContain('1.503');
    expect(linha?.textContent).toContain('Não processada: 3');
    expect(linha?.textContent).toContain('Processada: 1.500');
    expect(linha?.textContent).not.toContain('sem regra');
  });

  it('log que nunca recebeu nada', async () => {
    expect((await abrir([LOG])).querySelector('tbody tr')?.textContent).toContain('Nunca');
  });

  it('sem logs, diz onde cadastrar', async () => {
    expect((await abrir([])).querySelector('p a')?.getAttribute('href')).toBe('/cadastro-de-logs');
  });
});
