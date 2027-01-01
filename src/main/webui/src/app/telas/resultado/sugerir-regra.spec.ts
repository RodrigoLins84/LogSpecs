import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { providePrimeNG } from 'primeng/config';

import { Andamento, EventoResumido, MensagemAgrupada, RegraSugerida } from '../../api/models';
import { Assistente } from '../../compartilhado/assistente';
import { Origem } from '../../compartilhado/origem';
import { Nomes } from './nomes';
import { SugerirRegra } from './sugerir-regra';

const SUGESTOES = '/api/assistente/sugestoes';
const mensagem = (exemploId: number): MensagemAgrupada => ({
  processo: 'sshd',
  mensagem: `m${exemploId}`,
  eventos: 1,
  ocorrencias: 1,
  severidade: 'INFO',
  primeira: '2026-09-07T21:40:01',
  ultima: '2026-09-07T21:40:01',
  exemploId,
});
const vizinho = (id: number) =>
  ({ id, mensagem: `v${id}`, ocorridoEm: '2026-09-07T21:40:01' }) as EventoResumido;
const andamento = (mudanca: Partial<Andamento> = {}): Andamento => ({
  id: 's1',
  analiseId: 'a1',
  situacao: 'EM_ANDAMENTO',
  tentativa: 1,
  tentativas: 3,
  ...mudanca,
});

describe('SugerirRegra', () => {
  let http: HttpTestingController;
  let tela: ComponentFixture<SugerirRegra>;
  const texto = () => (document.body.textContent ?? '').replace(/\s+/g, ' ');
  const botao = (nome: string) =>
    [...document.querySelectorAll('button')].find((b) => b.textContent?.trim() === nome);

  beforeEach(() => {
    localStorage.clear();
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        providePrimeNG(),
        {
          provide: Assistente,
          useValue: { motivo: signal(undefined), verificando: signal(false) },
        },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
    tela.destroy();
    vi.useRealTimers();
  });

  async function abrir(
    marcadas: MensagemAgrupada[],
    origem: Origem = { analiseId: 'a1' },
  ): Promise<void> {
    tela = TestBed.createComponent(SugerirRegra);
    tela.componentRef.setInput('origem', origem);
    tela.componentRef.setInput('marcadas', marcadas);
    tela.componentRef.setInput('nomes', new Nomes(undefined));
    await atualizar();
  }

  async function atualizar(): Promise<void> {
    for (let i = 0; i < 2; i++) {
      tela.detectChanges();
      await new Promise((r) => setTimeout(r));
    }
    tela.detectChanges();
  }

  async function clicar(nome: string): Promise<void> {
    expect(botao(nome), nome).toBeTruthy();
    botao(nome)?.click();
    await atualizar();
  }

  async function marcar(rotulo: string): Promise<void> {
    const alvo = document.querySelector<HTMLInputElement>(`input[aria-label="${rotulo}"]`);
    expect(alvo, rotulo).toBeTruthy();
    alvo?.click();
    await atualizar();
  }

  it('só deixa pedir com mensagens marcadas', async () => {
    await abrir([]);
    expect(botao('Sugerir regra')?.disabled).toBe(true);
    expect(texto()).toContain('Marque as mensagens');
  });

  it('pede, pergunta até ficar pronta e leva ao editor', async () => {
    await abrir([mensagem(7), mensagem(9)]);
    await clicar('Sugerir regra');
    await clicar('Pedir sugestão');
    const pedido = http.expectOne({ url: SUGESTOES, method: 'POST' });
    expect(pedido.request.body).toEqual({ analiseId: 'a1', eventos: [7, 9] });
    vi.useFakeTimers();
    pedido.flush(andamento());
    tela.detectChanges();
    expect(texto()).toContain('Tentativa 1 de 3');
    expect(botao('Sugerir regra')?.disabled).toBe(true);

    vi.advanceTimersByTime(2000);
    http.expectOne(`${SUGESTOES}/s1`).flush(andamento({ tentativa: 2 }));
    tela.detectChanges();
    expect(texto()).toContain('Tentativa 2 de 3');

    // Uma queda do servidor não faz desistir.
    vi.advanceTimersByTime(2000);
    http.expectOne(`${SUGESTOES}/s1`).error(new ProgressEvent('error'));
    tela.detectChanges();
    expect(texto()).toContain('O servidor não respondeu');

    vi.advanceTimersByTime(2000);
    const sugestao = { valida: true } as RegraSugerida;
    http.expectOne(`${SUGESTOES}/s1`).flush(andamento({ situacao: 'PRONTA', sugestao }));
    tela.detectChanges();
    expect(texto()).not.toContain('O servidor não respondeu');
    const ligacao = [...document.querySelectorAll('a')].find((a) =>
      a.textContent?.includes('Abrir no editor'),
    );
    expect(ligacao?.getAttribute('href')).toBe('/regras?sugestao=s1');
    vi.advanceTimersByTime(10_000);
    http.expectNone(`${SUGESTOES}/s1`);
  });

  it('nunca diz que uma sugestão com erros está pronta para usar', async () => {
    localStorage.setItem('logspec.sugestao', 's1');
    await abrir([]);
    const sugestao = { valida: false } as RegraSugerida;
    http.expectOne(`${SUGESTOES}/s1`).flush(andamento({ situacao: 'PRONTA', sugestao }));
    await atualizar();
    expect(texto()).toContain('ainda tem erros');
    expect(texto()).not.toContain('está pronta');
  });

  it('retoma depois de recarregar a página, e cancelar avisa o servidor', async () => {
    localStorage.setItem('logspec.sugestao', 's1');
    await abrir([mensagem(7)]);
    http.expectOne(`${SUGESTOES}/s1`).flush(andamento({ analiseId: 'outra' }));
    await atualizar();
    expect(texto()).toContain('de outra análise');
    await clicar('Cancelar sugestão');
    http.expectOne({ url: `${SUGESTOES}/s1`, method: 'DELETE' }).flush(null);
    await atualizar();
    expect(localStorage.getItem('logspec.sugestao')).toBeNull();
    expect(botao('Sugerir regra')?.disabled).toBe(false);
  });

  it('esquece em silêncio uma sugestão antiga que já expirou', async () => {
    localStorage.setItem('logspec.sugestao', 's1');
    await abrir([]);
    http
      .expectOne(`${SUGESTOES}/s1`)
      .flush({ detail: 'não existe mais' }, { status: 404, statusText: 'x' });
    await atualizar();
    expect(texto()).not.toContain('não existe mais');
    expect(localStorage.getItem('logspec.sugestao')).toBeNull();
  });

  it('em um log contínuo, pede as linhas vizinhas e manda o período', async () => {
    const origem = { logId: 'l1', de: '2026-09-07T21:00:00', ate: '2026-09-07T22:00:00.999999' };
    localStorage.setItem('logspec.sugestao', 's1');
    await abrir([mensagem(7)], origem);
    http
      .expectOne(`${SUGESTOES}/s1`)
      .flush(andamento({ situacao: 'FALHOU', erro: 'Sem conexão', analiseId: 'a1' }));
    await atualizar();
    expect(texto()).toContain('de uma análise');
    await clicar('Sugerir regra');
    document.querySelector<HTMLInputElement>('#mesmo-grupo')?.click();
    await atualizar();
    const proximo = (numero: number) => ({
      numero,
      mensagem: `v${numero}`,
      ocorridoEm: origem.de,
      nomeDaRegra: numero === 8 ? 'Regra oito' : undefined,
    });
    http.expectOne('/api/logs/l1/linhas/7/vizinhos').flush([proximo(7), proximo(8)]);
    await atualizar();
    expect(texto()).toContain('Reconhecida por Regra oito');
    await marcar('No grupo: v8');
    await clicar('Pedir sugestão');
    const pedido = http.expectOne({ url: SUGESTOES, method: 'POST' });
    expect(pedido.request.body).toEqual({ ...origem, eventos: [7, 8], primeira: 7 });
    pedido.flush({ detail: 'x' }, { status: 409, statusText: 'x' });
    await atualizar();
  });

  it('escolhe a primeira linha e as outras do grupo', async () => {
    await abrir([mensagem(9), mensagem(7)]);
    await clicar('Sugerir regra');
    document.querySelector<HTMLInputElement>('#mesmo-grupo')?.click();
    await atualizar();
    http
      .expectOne('/api/analises/a1/eventos/7/vizinhos')
      .flush([vizinho(6), vizinho(7), vizinho(8), vizinho(9), vizinho(10)]);
    await atualizar();
    const caixa = (id: number) =>
      document.querySelector<HTMLInputElement>(`input[aria-label="No grupo: v${id}"]`);
    // Começa pela seleção da lista.
    expect(caixa(9)?.checked).toBe(true);
    expect(caixa(8)?.checked).toBe(false);
    expect(caixa(6)?.disabled).toBe(true);

    await marcar('Primeira linha: v9');
    expect(botao('Pedir sugestão')?.disabled).toBe(true);
    expect(texto()).toContain('Marque ao menos uma linha depois da primeira');
    await marcar('Primeira linha: v6');
    await marcar('No grupo: v8');
    await marcar('No grupo: v10');
    await clicar('Pedir sugestão');
    const pedido = http.expectOne({ url: SUGESTOES, method: 'POST' });
    expect(pedido.request.body).toEqual({ analiseId: 'a1', eventos: [6, 8, 10], primeira: 6 });
    pedido.flush({ detail: 'Já há uma sugestão' }, { status: 409, statusText: 'x' });
    await atualizar();
    expect(texto()).toContain('Já há uma sugestão');
  });
});
