import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  provideHttpClientTesting,
  TestRequest,
} from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';

import { LinhaDoPainel, LogComPeriodo, ResumoDoLog } from '../../api/models';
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
const SEVERIDADES = { critico: 0, erro: 1, aviso: 0, info: 1234, semSeveridade: 2 };
const CONTAGEM = { total: 6, naoProcessadas: 0, processadas: 4, semRegra: 2 };

const RESUMO: ResumoDoLog[] = [
  {
    log: { ...LOG.log, ultimoRecebimento: '2026-12-29T12:00:00Z' },
    linhas: { total: 1503, naoProcessadas: 3, processadas: 1488, semRegra: 12 },
  },
  {
    log: { ...LOG.log, id: 'l2', nome: 'kernel', maquina: 'servidor' },
    linhas: { total: 0, naoProcessadas: 0, processadas: 0, semRegra: 0 },
  },
];

@Component({ template: '' })
class Vazia {}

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
    http.expectOne('/api/logs/resumo').flush(RESUMO);
    await atualizar();
  }

  const pedido = (final: string): TestRequest =>
    http.expectOne((r) => r.url === `/api/logs/l1/${final}`);
  const periodo = (p: TestRequest) => [p.request.params.get('de'), p.request.params.get('ate')];

  /** A contagem por severidade só é pedida depois da contagem por situação. */
  async function contar(contagem = CONTAGEM): Promise<void> {
    // Cópia: uma resposta de verdade é sempre um objeto novo.
    pedido('contagem').flush({ ...contagem });
    await atualizar();
    pedido('contagem-por-severidade').flush(SEVERIDADES);
  }

  async function responder(contagem = CONTAGEM, itens = [LINHA]): Promise<void> {
    await contar(contagem);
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
        provideRouter(
          [
            { path: 'logs/:id', component: Log },
            { path: 'analises/:id', component: Vazia },
          ],
          withComponentInputBinding(),
        ),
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
    const severidades = raiz().querySelector('[aria-label="Linhas por severidade"]');
    expect(severidades?.textContent?.replace(/\s+/g, ' ').trim()).toBe(
      'Crítico: 0Erro: 1Aviso: 0Informação: 1.234Sem severidade: 2',
    );
    const criar = legenda?.querySelector('a');
    expect(criar?.textContent).toContain('Criar regras para as linhas sem regra');
    expect(decodeURIComponent(criar?.getAttribute('href') ?? '')).toBe(
      '/logs/l1/sem-regra?de=2026-12-29T00:00:00&ate=2026-12-29T23:59:59',
    );
    expect(legenda?.textContent).toContain('Total no período: 6 linhas');
    expect(raiz().querySelector('tbody')?.textContent).toContain(ATAQUE);
    expect(raiz().querySelector('tbody script, tbody img')).toBeNull();
  });

  it('um período longo é lido em páginas de 24 horas, e contado inteiro', async () => {
    await abrir('/logs/l1?de=2026-12-01T10:00:00&ate=2026-12-03T09:00:00&situacao=SEM_REGRA');
    const contagem = pedido('contagem');
    expect(periodo(contagem)).toEqual(['2026-12-01T10:00:00', '2026-12-03T09:00:00.999999']);
    contagem.flush(CONTAGEM);
    await atualizar();
    const porSeveridade = pedido('contagem-por-severidade');
    expect(periodo(porSeveridade)).toEqual(['2026-12-01T10:00:00', '2026-12-03T09:00:00.999999']);
    porSeveridade.flush(SEVERIDADES);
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

  it('filtra por severidade a partir do endereço, e limpar tira todos os filtros', async () => {
    const dia = '/logs/l1?de=2026-12-29T00:00:00&ate=2026-12-29T23:59:59';
    await abrir(`${dia}&severidade=ERRO,CRITICO,OUTRA&situacao=PROCESSADA`);
    await contar();
    const linhas = pedido('linhas');
    expect(linhas.request.params.getAll('severidade')).toEqual(['ERRO', 'CRITICO']);
    expect(linhas.request.params.getAll('situacao')).toEqual(['PROCESSADA']);
    linhas.flush({ itens: [], total: 0, pagina: 0, tamanho: 200 });
    await atualizar();
    await clicar('Limpar filtros');
    expect(url()).toBe(dia);
    expect(pedido('linhas').request.params.has('severidade')).toBe(false);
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

  it('cria a análise do período inteiro, sem os filtros, e a abre', async () => {
    await abrir('/logs/l1?de=2026-12-29T00:00:00&ate=2026-12-29T23:59:59&severidade=ERRO');
    await responder();
    await clicar('Criar análise do período');
    http
      .expectOne('/api/logs/l1/analises')
      .flush({ detail: 'Não há linhas neste período' }, { status: 422, statusText: 'x' });
    await atualizar();
    expect(texto()).toContain('Não há linhas neste período');
    await clicar('Criar análise do período');
    const envio = http.expectOne('/api/logs/l1/analises');
    expect(envio.request.body).toEqual({
      de: '2026-12-29T00:00:00',
      ate: '2026-12-29T23:59:59.999999',
    });
    envio.flush({ id: 'a1' });
    await atualizar();
    expect(url()).toBe('/analises/a1');
  });

  it('mostra os logs disponíveis ao lado e troca de log sem deixar nada do anterior', async () => {
    await abrir('/logs/l1?de=2026-12-29T00:00:00&ate=2026-12-29T23:59:59&severidade=ERRO');
    await responder();
    const [atual, outro] = raiz().querySelectorAll<HTMLAnchorElement>('app-sumario-de-logs a');
    expect(atual.getAttribute('aria-current')).toBe('page');
    for (const parte of ['syslog_atanasio', '1.503 linhas', '12 sem regra', '3 a processar']) {
      expect(atual.textContent).toContain(parte);
    }
    expect(outro.hasAttribute('aria-current')).toBe(false);
    expect(outro.textContent).toContain('Nunca recebeu linhas');
    expect(outro.textContent).not.toContain('sem regra');

    await clicar('Criar análise do período');
    const analise = http.expectOne('/api/logs/l1/analises');
    outro.click();
    await atualizar();
    http.expectOne('/api/logs/l2').flush({ ...LOG, log: RESUMO[1].log });
    await atualizar();
    // O período e os filtros eram do outro log: abre o último dia deste.
    expect(url()).toBe('/logs/l2?de=2026-12-29T00:00:00&ate=2026-12-29T23:59:59');
    expect(raiz().querySelector('tbody tr')).toBeNull();
    expect(outro.getAttribute('aria-current')).toBe('page');
    http.expectOne((r) => r.url === '/api/logs/l2/contagem').flush({ ...CONTAGEM });
    http
      .expectOne((r) => r.url === '/api/logs/l2/linhas')
      .flush({ itens: [LINHA], total: 1, pagina: 0, tamanho: 200 });
    await atualizar();
    http.expectOne((r) => r.url === '/api/logs/l2/contagem-por-severidade').flush(SEVERIDADES);
    // A resposta atrasada não tira o usuário do log que ele abriu.
    analise.flush({ id: 'a1' });
    await atualizar();
    expect(url()).toContain('/logs/l2');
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
