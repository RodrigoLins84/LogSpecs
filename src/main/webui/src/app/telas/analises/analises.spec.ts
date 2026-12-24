import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { Analise } from '../../api/models';
import { Analises } from './analises';

const CONCLUIDA: Analise = {
  id: 'a1',
  situacao: 'CONCLUIDA',
  dataReferencia: '2026-09-08',
  regras: { id: 'v1', conjuntoId: 'c1', conjunto: 'Orange Pi', numero: 3 },
  arquivos: [{ ordem: 0, nome: '<b>syslog</b>', sha256: '', tamanho: 10 }],
  inicioLog: '2026-09-07T21:40:01',
  fimLog: '2026-09-07T22:09:59',
  criadaEm: '2026-09-08T12:00:00Z',
  porSeveridade: { CRITICO: 1, ERRO: 5, AVISO: 0, INFO: 1254 },
};

describe('Analises', () => {
  let tela: ComponentFixture<Analises>;
  let http: HttpTestingController;
  const texto = () => (tela.nativeElement as HTMLElement).textContent ?? '';

  beforeEach(() => {
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    tela = TestBed.createComponent(Analises);
    tela.detectChanges();
  });

  afterEach(() => {
    http.verify();
    vi.useRealTimers();
  });

  async function responder(analises: Analise[]): Promise<void> {
    http.expectOne('/api/analises').flush(analises);
    await Promise.resolve();
    tela.detectChanges();
  }

  it('mostra carregando e depois a lista vazia', async () => {
    expect(texto()).toContain('Carregando');
    await responder([]);
    expect(texto()).toContain('Nenhuma análise ainda');
  });

  it('mostra período, severidades com eventos e o nome do arquivo como texto', async () => {
    await responder([CONCLUIDA]);
    expect(texto()).toContain('07/09/2026 21:40:01 a 22:09:59');
    expect(texto()).toContain('Informação: 1.254');
    expect(texto()).not.toContain('Aviso:');
    expect(texto()).toContain('Orange Pi, versão 3');
    expect(texto()).toContain('<b>syslog</b>');
    expect((tela.nativeElement as HTMLElement).querySelector('td b')).toBeNull();
  });

  it('mostra o motivo do erro e tenta de novo', async () => {
    http
      .expectOne('/api/analises')
      .flush({ detail: 'Banco fora do ar' }, { status: 500, statusText: 'x' });
    await Promise.resolve();
    tela.detectChanges();
    expect(texto()).toContain('Banco fora do ar');

    (tela.nativeElement as HTMLElement).querySelector<HTMLElement>('app-erro button')?.click();
    tela.detectChanges();
    await responder([CONCLUIDA]);
    expect(texto()).toContain('Concluída');
  });

  it('só recarrega sozinha enquanto houver análise em andamento', async () => {
    await responder([{ ...CONCLUIDA, situacao: 'PROCESSANDO' }]);
    expect(texto()).toContain('Processando');
    vi.advanceTimersByTime(1500);
    tela.detectChanges();
    await responder([CONCLUIDA]);
    expect(texto()).toContain('Concluída');
    vi.advanceTimersByTime(10_000);
    tela.detectChanges();
    http.expectNone('/api/analises');
  });
});
