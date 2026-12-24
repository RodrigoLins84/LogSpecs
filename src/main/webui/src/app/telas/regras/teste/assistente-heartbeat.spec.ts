import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { providePrimeNG } from 'primeng/config';

import { ConjuntoRegras } from '../modelo';
import { AssistenteHeartbeat, Medida } from './assistente-heartbeat';

const REGRAS = {
  versao: '1.0',
  nome: 'pi',
  regras: [
    { id: 'gpio', nome: 'GPIO', padrao: [{ tipo: 'variavel', nome: 'pino', formato: 'inteiro' }] },
    { id: 'cron', nome: 'CRON', padrao: [] },
  ],
} as unknown as ConjuntoRegras;
const HEARTBEAT = {
  id: 'hb',
  nome: 'HB',
  regra: 'gpio',
  chave: ['pino'],
  intervaloSegundos: 60,
  toleranciaSegundos: 10,
  severidade: 'ERRO',
};
const SUGESTAO = {
  intervaloSegundos: 11,
  toleranciaSegundos: 5.5,
  ocorrencias: 134,
  series: 1,
  menorSegundos: 10,
  maiorSegundos: 330,
  distancias: 133,
  acimaDoLimite: 1,
};

describe('AssistenteHeartbeat', () => {
  let tela: ComponentFixture<AssistenteHeartbeat>;
  let http: HttpTestingController;
  const texto = () => ((tela.nativeElement as HTMLElement).textContent ?? '').replace(/\s+/g, ' ');

  async function atualizar(): Promise<void> {
    for (let i = 0; i < 2; i++) {
      await new Promise((r) => setTimeout(r));
      tela.detectChanges();
    }
  }

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), providePrimeNG()],
    });
    http = TestBed.inject(HttpTestingController);
    tela = TestBed.createComponent(AssistenteHeartbeat);
    tela.componentRef.setInput('conjunto', REGRAS);
    tela.componentRef.setInput('heartbeat', HEARTBEAT);
    await atualizar();
    http.expectOne('/api/analises').flush([
      {
        id: 'an',
        situacao: 'CONCLUIDA',
        arquivos: [{ nome: 'syslog' }],
        regras: { numero: 1 },
        criadaEm: '2026-09-08T12:00:00Z',
      },
    ]);
    await atualizar();
  });

  afterEach(() => http.verify());

  it('mede a regra do bloco, mostra os intervalos e entrega a sugestão', async () => {
    const pedido = http.expectOne('/api/regras/sugerir-heartbeat');
    expect(pedido.request.body).toEqual({ analiseId: 'an', regra: 'gpio', chave: ['pino'] });
    pedido.flush(SUGESTAO);
    await atualizar();
    expect(texto()).toContain('Maior intervalo330 s');
    expect(texto()).toContain('a cada 11 s, com tolerância de 5,5 s');
    expect(texto()).toContain('1 intervalo de 133 seriam falha');

    let aceita: Medida | undefined;
    tela.componentInstance.aceita.subscribe((m) => (aceita = m));
    [...(tela.nativeElement as HTMLElement).querySelectorAll('button')]
      .find((b) => b.textContent?.includes('Usar a sugestão'))
      ?.click();
    expect(aceita).toEqual({
      regra: 'gpio',
      chave: ['pino'],
      intervaloSegundos: 11,
      toleranciaSegundos: 5.5,
    });
  });

  it('mede de novo quando o bloco passa a vigiar outra regra, e explica se não há repetições', async () => {
    const antigo = http.expectOne('/api/regras/sugerir-heartbeat');
    tela.componentRef.setInput('heartbeat', { ...HEARTBEAT, regra: 'cron', chave: [] });
    await atualizar();
    expect(antigo.cancelled).toBe(true);
    const pedido = http.expectOne('/api/regras/sugerir-heartbeat');
    expect(pedido.request.body).toEqual({ analiseId: 'an', regra: 'cron', chave: [] });
    pedido.flush(
      { detail: 'Não há repetições suficientes' },
      { status: 422, statusText: 'Unprocessable' },
    );
    await atualizar();
    expect(texto()).toContain('Não há repetições suficientes');
    expect(texto()).not.toContain('Usar a sugestão');
  });
});
