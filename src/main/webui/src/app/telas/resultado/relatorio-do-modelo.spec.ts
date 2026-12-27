import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { RelatorioDescritivo } from '../../api/models';
import { Assistente } from '../../compartilhado/assistente';
import { RelatorioDoModelo } from './relatorio-do-modelo';

const ATAQUE = '<img src=x onerror=alert(1)>\n<b>fim</b>';
const RELATORIO: RelatorioDescritivo = {
  texto: ATAQUE,
  modelo: 'gemma',
  cortado: true,
  geradoEm: '2026-12-27T12:00:00Z',
};

describe('RelatorioDoModelo', () => {
  const motivo = signal<string | undefined>(undefined);
  let http: HttpTestingController;
  let tela: ComponentFixture<RelatorioDoModelo>;
  const raiz = () => tela.nativeElement as HTMLElement;
  const texto = () => (raiz().textContent ?? '').replace(/\s+/g, ' ');
  const botao = (nome: string) =>
    [...raiz().querySelectorAll('button')].find((b) => b.textContent?.trim() === nome);

  beforeEach(async () => {
    motivo.set(undefined);
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        // A verificação da conexão é testada em explicacao.spec.ts.
        {
          provide: Assistente,
          useValue: { motivo, verificando: signal(false), verificar: () => undefined },
        },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    tela = TestBed.createComponent(RelatorioDoModelo);
    tela.componentRef.setInput('analiseId', 'a1');
    await atualizar();
  });

  afterEach(() => http.verify());

  async function atualizar(): Promise<void> {
    tela.detectChanges();
    await new Promise((r) => setTimeout(r));
    tela.detectChanges();
  }

  async function clicar(nome: string) {
    botao(nome)?.click();
    await atualizar();
    return http.expectOne('/api/analises/a1/relatorio-descritivo');
  }

  it('mostra o relatório como texto, com o aviso', async () => {
    const pedido = await clicar('Gerar relatório');
    expect(pedido.request.method).toBe('POST');
    expect(botao('Gerar relatório')?.disabled).toBe(true);
    pedido.flush(RELATORIO);
    await atualizar();
    expect(raiz().querySelector('.texto')?.textContent).toBe(ATAQUE);
    expect(raiz().querySelector('img, b')).toBeNull();
    expect(texto()).toContain('Escrito por gemma em 27/12/2026');
    expect(texto()).toContain('Pode conter erros');
    expect(texto()).toContain('parou antes de terminar');
  });

  it('uma falha ao gerar de novo não perde o relatório gravado', async () => {
    tela.componentRef.setInput('gravado', { ...RELATORIO, texto: 'o anterior' });
    await atualizar();
    (await clicar('Gerar de novo')).flush(
      { detail: 'Sem conexão com o LM Studio' },
      { status: 502, statusText: 'x' },
    );
    await atualizar();
    expect(texto()).toContain('Sem conexão com o LM Studio');
    expect(texto()).toContain('o anterior');
    expect(botao('Gerar de novo')?.disabled).toBe(false);
  });

  it('cancelar e sair da tela desfazem o pedido', async () => {
    const primeiro = await clicar('Gerar relatório');
    botao('Cancelar')?.click();
    await atualizar();
    expect(primeiro.cancelled).toBe(true);
    expect(botao('Cancelar')).toBeUndefined();

    const segundo = await clicar('Gerar relatório');
    tela.destroy();
    expect(segundo.cancelled).toBe(true);
  });

  it('sem o LM Studio, desativa o botão com o motivo, mas mostra o gravado', async () => {
    tela.componentRef.setInput('gravado', { ...RELATORIO, texto: 'o anterior' });
    motivo.set('Abra o LM Studio');
    await atualizar();
    expect(botao('Gerar de novo')?.disabled).toBe(true);
    expect(texto()).toContain('Abra o LM Studio');
    expect(texto()).toContain('o anterior');
  });
});
