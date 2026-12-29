import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  provideHttpClientTesting,
  TestRequest,
} from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';

import { LinhaDoPainel, LogComPeriodo } from '../../api/models';
import { Log } from './log';

const ATAQUE = '<script>alert(1)</script><img src=x onerror=alert(1)>';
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
const LINHA: LinhaDoPainel = {
  numero: 7,
  horario: '2026-12-29T09:00:00',
  situacao: 'SEM_REGRA',
  severidade: 'INFO',
  texto: ATAQUE,
  cortada: false,
};
const CONTAGEM = { total: 6, naoProcessadas: 0, processadas: 4, semRegra: 2 };

describe('Log', () => {
  let http: HttpTestingController;
  let navegacao: RouterTestingHarness;
  const raiz = () => navegacao.routeNativeElement as HTMLElement;
  const texto = () => (document.body.textContent ?? '').replace(/\s+/g, ' ');
  const url = () => decodeURIComponent(TestBed.inject(Router).url);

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

  const pedido = (final: string): TestRequest =>
    http.expectOne((r) => r.url === `/api/logs/l1/${final}`);
  const periodo = (p: TestRequest) => [p.request.params.get('de'), p.request.params.get('ate')];

  async function responder(contagem = CONTAGEM, itens = [LINHA]): Promise<void> {
    pedido('contagem').flush(contagem);
    pedido('linhas').flush({ itens, total: itens.length, pagina: 0, tamanho: 200 });
    await atualizar();
  }

  async function clicar(nome: string): Promise<void> {
    const botao = [...document.querySelectorAll('button')].find(
      (b) => (b.getAttribute('aria-label') ?? b.textContent?.trim()) === nome,
    );
    expect(botao, nome).toBeTruthy();
    botao?.click();
    await atualizar();
  }

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: 'logs/:id', component: Log }], withComponentInputBinding()),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('abre o último dia com linhas, com a legenda, e HTML aparece como texto', async () => {
    await abrir('/logs/l1');
    expect(url()).toBe('/logs/l1?de=2026-12-29T00:00:00&ate=2026-12-29T23:59:59');
    await responder();
    const legenda = raiz().querySelector('section[aria-label=Legenda]');
    expect(legenda?.textContent).toContain('Não processada: 0');
    expect(legenda?.textContent).toContain('Processada: 4');
    expect(legenda?.textContent).toContain('Processada, sem regra compatível: 2');
    expect(legenda?.textContent).toContain('Total no período: 6 linhas');
    expect(raiz().querySelector('tbody')?.textContent).toContain(ATAQUE);
    expect(raiz().querySelector('tbody script, tbody img')).toBeNull();
  });

  it('um período longo é lido em páginas de 24 horas, e contado inteiro', async () => {
    await abrir('/logs/l1?de=2026-12-01T10:00:00&ate=2026-12-03T09:00:00&situacao=SEM_REGRA');
    const contagem = pedido('contagem');
    expect(periodo(contagem)).toEqual(['2026-12-01T10:00:00', '2026-12-03T09:00:00.999999']);
    contagem.flush(CONTAGEM);
    const primeira = pedido('linhas');
    expect(periodo(primeira)).toEqual(['2026-12-01T10:00:00', '2026-12-02T09:59:59.999999']);
    expect(primeira.request.params.getAll('situacao')).toEqual(['SEM_REGRA']);
    primeira.flush({ itens: [LINHA], total: 1, pagina: 0, tamanho: 200 });
    await atualizar();
    expect(texto()).toContain('Página 1 de 2');

    await clicar('24 horas seguintes');
    expect(url()).toContain('pagina=2');
    const segunda = pedido('linhas');
    expect(periodo(segunda)).toEqual(['2026-12-02T10:00:00', '2026-12-03T09:00:00.999999']);
    segunda.flush({ itens: [], total: 0, pagina: 0, tamanho: 200 });
    await atualizar();
    expect(texto()).toContain('Nenhuma linha destas horas tem estes filtros.');
  });

  it('não consulta um período invertido', async () => {
    await abrir('/logs/l1?de=2026-12-29T00:00:00&ate=2026-12-29T23:59:59');
    await responder();
    const ate = raiz().querySelector<HTMLInputElement>('#ate');
    if (ate) {
      ate.value = '2026-12-28T00:00';
      ate.dispatchEvent(new Event('input'));
    }
    await clicar('Mostrar');
    expect(texto()).toContain('A data final não pode ser antes da inicial.');
  });

  it('reprocessa o período inteiro só depois de confirmar', async () => {
    await abrir('/logs/l1?de=2026-12-29T00:00:00&ate=2026-12-29T23:59:59');
    await responder();
    await clicar('Reprocessar período');
    expect(texto()).toContain('Aplicar de novo as regras a 6 linhas');
    http.expectNone('/api/logs/l1/reprocessamento');
    await clicar('Reprocessar');
    const envio = http.expectOne('/api/logs/l1/reprocessamento');
    expect(envio.request.body).toEqual({
      de: '2026-12-29T00:00:00',
      ate: '2026-12-29T23:59:59.999999',
    });
    envio.flush({ de: '2026-12-28T23:59:58', ate: '2026-12-29T09:00:00', linhas: 8 });
    await atualizar();
    await responder();
    expect(texto()).toContain(
      'Reprocessando 8 linhas, de 28/12/2026 23:59:58 a 29/12/2026 09:00:00.',
    );
  });

  it('abre uma linha que ainda não tem evento', async () => {
    await abrir('/logs/l1?de=2026-12-29T00:00:00&ate=2026-12-29T23:59:59');
    await responder();
    await clicar('Abrir a linha 7');
    pedido('linhas/7').flush({ linha: { ...LINHA, situacao: 'NAO_PROCESSADA' } });
    await atualizar();
    expect(texto()).toContain('Ainda sem evento');
  });

  it('log que nunca recebeu nada', async () => {
    await abrir('/logs/l1', { log: LOG.log });
    expect(texto()).toContain('A máquina ainda não enviou nenhuma linha.');
  });
});
