import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';

import { LogComPeriodo, MensagemAgrupada } from '../../api/models';
import { Assistente } from '../../compartilhado/assistente';
import { SemRegra } from './sem-regra';

const ATAQUE = '<img src=x onerror=alert(1)>';
const LOG: LogComPeriodo = {
  log: {
    id: 'l1',
    nome: 'syslog_atanasio',
    maquina: 'orangepi',
    caminho: '/var/log/syslog',
    tipo: { id: 't1', nome: 'Placas' },
    criadoEm: '2026-12-29T12:00:00Z',
  },
  periodo: { inicio: '2026-12-01T10:00:00', fim: '2026-12-29T09:00:00.5' },
};
const MENSAGEM: MensagemAgrupada = {
  processo: 'app',
  mensagem: ATAQUE,
  eventos: 2,
  ocorrencias: 5,
  severidade: 'INFO',
  primeira: '2026-12-29T08:00:00',
  ultima: '2026-12-29T09:00:00',
  exemploId: 42,
};

describe('SemRegra', () => {
  let http: HttpTestingController;
  let navegacao: RouterTestingHarness;
  const raiz = () => navegacao.routeNativeElement as HTMLElement;
  const texto = () => (raiz().textContent ?? '').replace(/\s+/g, ' ');

  async function atualizar(): Promise<void> {
    for (let i = 0; i < 4; i++) {
      navegacao.detectChanges();
      await new Promise((r) => setTimeout(r));
    }
    navegacao.detectChanges();
  }

  async function abrir(endereco: string, log = LOG): Promise<void> {
    navegacao = await RouterTestingHarness.create(endereco);
    http.expectOne('/api/logs/l1').flush(log);
    await atualizar();
  }

  async function responder(itens: MensagemAgrupada[]): Promise<URLSearchParams> {
    const pedido = http.expectOne((r) => r.url === '/api/logs/l1/sem-regra');
    pedido.flush({ itens, total: itens.length, pagina: 0, tamanho: 50 });
    await atualizar();
    return new URLSearchParams(pedido.request.params.toString());
  }

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter(
          [{ path: 'logs/:id/sem-regra', component: SemRegra }],
          withComponentInputBinding(),
        ),
        provideHttpClient(),
        provideHttpClientTesting(),
        {
          provide: Assistente,
          useValue: {
            motivo: signal(undefined),
            verificando: signal(false),
            verificar: () => undefined,
          },
        },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('lista as mensagens do período e pede a explicação pelo número da linha', async () => {
    await abrir('/logs/l1/sem-regra?de=2026-12-28T10:00:00&ate=2026-12-29T10:00:00');
    const consulta = await responder([MENSAGEM]);
    expect(consulta.get('de')).toBe('2026-12-28T10:00:00');
    expect(consulta.get('ate')).toBe('2026-12-29T10:00:00.999999');
    expect(texto()).toContain('syslog_atanasio');
    expect(texto()).toContain(ATAQUE);
    expect(raiz().querySelector('img')).toBeNull();
    const voltar = raiz().querySelector('a')?.getAttribute('href') ?? '';
    expect(decodeURIComponent(voltar)).toBe(
      '/logs/l1?de=2026-12-28T10:00:00&ate=2026-12-29T10:00:00',
    );

    raiz().querySelector<HTMLElement>('input[type=checkbox]')?.click();
    await atualizar();
    raiz().querySelector<HTMLElement>('app-explicacao button')?.click();
    await atualizar();
    const pedido = http.expectOne('/api/assistente/explicar');
    expect(pedido.request.body).toEqual({ logId: 'l1', eventos: [42] });

    const exemplo = [...raiz().querySelectorAll('button')].find(
      (b) => b.textContent?.trim() === 'Ver exemplo',
    );
    exemplo?.click();
    await atualizar();
    http.expectOne('/api/logs/l1/linhas/42');
  });

  it('sem período no endereço, usa o último dia com linhas', async () => {
    await abrir('/logs/l1/sem-regra');
    const consulta = await responder([]);
    expect(consulta.get('de')).toBe('2026-12-29T00:00:00');
    expect(consulta.get('ate')).toBe('2026-12-29T23:59:59.999999');
    expect(texto()).toContain('As regras reconheceram todos os eventos');
  });

  it('diz quando o log ainda não recebeu nada', async () => {
    await abrir('/logs/l1/sem-regra', { log: LOG.log });
    expect(texto()).toContain('ainda não enviou nenhuma linha');
  });
});
