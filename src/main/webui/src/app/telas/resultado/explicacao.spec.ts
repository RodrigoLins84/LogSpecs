import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { Explicacao } from '../../api/models';
import { Assistente } from '../../compartilhado/assistente';
import { ExplicacaoDoModelo } from './explicacao';

const MODELOS = '/api/assistente/modelos';
const ATAQUE = '<img src=x onerror=alert(1)>\n<b>fim</b>';
const RESPOSTA: Explicacao = {
  texto: ATAQUE,
  modelo: 'gemma',
  linhas: 40,
  linhasFora: 3,
  linhasReduzidas: 1,
  cortada: true,
};

describe('ExplicacaoDoModelo', () => {
  let http: HttpTestingController;
  let tela: ComponentFixture<ExplicacaoDoModelo>;
  const raiz = () => tela.nativeElement as HTMLElement;
  const texto = () => (raiz().textContent ?? '').replace(/\s+/g, ' ');
  const botao = (nome: string) =>
    [...raiz().querySelectorAll('button')].find((b) => b.textContent?.trim() === nome);

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
    tela = TestBed.createComponent(ExplicacaoDoModelo);
    tela.componentRef.setInput('origem', { analiseId: 'a1' });
    await marcar([7, 9]);
    expect(botao('Explicar')?.disabled).toBe(true);
    expect(texto()).toContain('Verificando a conexão');
    await responderConfiguracao('gemma');
    http.expectOne(MODELOS).flush({ modelos: ['gemma'] });
    await atualizar();
    expect(botao('Explicar')?.disabled).toBe(false);
    expect(botao('Verificar de novo')).toBeUndefined();
  });

  afterEach(() => http.verify());

  async function atualizar(): Promise<void> {
    tela.detectChanges();
    await new Promise((r) => setTimeout(r));
    tela.detectChanges();
  }

  async function responderConfiguracao(modelo?: string): Promise<void> {
    http
      .expectOne('/api/assistente/configuracao')
      .flush({ endereco: 'http://localhost:1234/v1', modelo });
    await atualizar();
  }

  async function marcar(eventos: number[]): Promise<void> {
    tela.componentRef.setInput('eventos', eventos);
    await atualizar();
  }

  async function explicar() {
    botao('Explicar')?.click();
    await atualizar();
    return http.expectOne('/api/assistente/explicar');
  }

  it('mostra a resposta como texto, com o aviso e o que ficou de fora', async () => {
    const pedido = await explicar();
    expect(pedido.request.body).toEqual({ analiseId: 'a1', eventos: [7, 9] });
    expect(botao('Explicar')?.disabled).toBe(true);
    pedido.flush(RESPOSTA);
    await atualizar();
    expect(raiz().querySelector('.texto')?.textContent).toBe(ATAQUE);
    expect(raiz().querySelector('img, b')).toBeNull();
    expect(texto()).toContain('Escrito por gemma a partir de 40 linhas');
    expect(texto()).toContain('Pode conter erros');
    expect(texto()).toContain('Ficaram de fora 3 linhas');
    expect(texto()).toContain('1 linha longa foi enviada sem o final');
    expect(texto()).toContain('parou antes de terminar');

    expect(texto()).not.toContain('A seleção mudou');
    await marcar([9]);
    expect(texto()).toContain('A seleção mudou');
  });

  it('em um log contínuo, manda o log e os números das linhas', async () => {
    tela.componentRef.setInput('origem', { logId: 'l1', de: 'x', ate: 'y' });
    const pedido = await explicar();
    expect(pedido.request.body).toEqual({ logId: 'l1', eventos: [7, 9] });
    pedido.flush(RESPOSTA);
  });

  it('cancelar desfaz o pedido e deixa pedir de novo', async () => {
    const pedido = await explicar();
    botao('Cancelar')?.click();
    await atualizar();
    expect(pedido.cancelled).toBe(true);
    expect(botao('Cancelar')).toBeUndefined();
    (await explicar()).flush({ ...RESPOSTA, texto: 'agora sim' });
    await atualizar();
    expect(texto()).toContain('agora sim');
  });

  it('sair da tela desfaz o pedido', async () => {
    const pedido = await explicar();
    tela.destroy();
    expect(pedido.cancelled).toBe(true);
  });

  it('mostra o motivo da falha', async () => {
    (await explicar()).flush(
      { detail: 'O LM Studio não terminou de responder' },
      { status: 504, statusText: 'x' },
    );
    await atualizar();
    expect(texto()).toContain('não terminou de responder');
    expect(botao('Explicar')?.disabled).toBe(false);
  });

  it('só aceita de 1 a 40 mensagens', async () => {
    await marcar([]);
    expect(botao('Explicar')?.disabled).toBe(true);
    expect(texto()).toContain('Marque de 1 a 40');
    await marcar(Array.from({ length: 41 }, (_, i) => i));
    expect(botao('Explicar')?.disabled).toBe(true);
    expect(texto()).toContain('São 41 mensagens marcadas');
  });

  it('fica desativado com o motivo até o LM Studio voltar', async () => {
    const verificar = async () => {
      botao('Verificar de novo')?.click();
      await atualizar();
    };
    TestBed.inject(Assistente).verificar();
    await atualizar();
    await responderConfiguracao('gemma');
    http.expectOne(MODELOS).flush({ detail: 'Abra o LM Studio' }, { status: 502, statusText: 'x' });
    await atualizar();
    expect(botao('Explicar')?.disabled).toBe(true);
    expect(texto()).toContain('Abra o LM Studio');
    expect(raiz().querySelector('a')?.getAttribute('href')).toBe('/configuracoes');

    await verificar();
    await responderConfiguracao();
    expect(botao('Explicar')?.disabled).toBe(true);
    expect(texto()).toContain('Escolha um modelo em Configurações');

    await verificar();
    await responderConfiguracao('gemma');
    http.expectOne(MODELOS).flush({ modelos: ['outro'] });
    await atualizar();
    expect(texto()).toContain('O modelo gemma não está mais no LM Studio');

    await verificar();
    await responderConfiguracao('gemma');
    http.expectOne(MODELOS).flush({ modelos: ['gemma'] });
    await atualizar();
    expect(botao('Explicar')?.disabled).toBe(false);
  });
});
