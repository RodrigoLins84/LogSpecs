import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';

import { Configuracoes } from './configuracoes';

const ENDERECO = 'http://localhost:1234/v1';
const CONFIGURACAO = '/api/assistente/configuracao';
const MODELOS = '/api/assistente/modelos';

describe('Configuracoes', () => {
  let http: HttpTestingController;
  let tela: ComponentFixture<Configuracoes>;
  const raiz = () => tela.nativeElement as HTMLElement;
  const texto = () => raiz().textContent ?? '';

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    tela = TestBed.createComponent(Configuracoes);
  });

  afterEach(() => http.verify());

  async function atualizar(): Promise<void> {
    tela.detectChanges();
    await new Promise((r) => setTimeout(r));
    tela.detectChanges();
  }

  async function abrir(modelo?: string): Promise<void> {
    await atualizar();
    http.expectOne(CONFIGURACAO).flush({ endereco: ENDERECO, modelo });
    await atualizar();
  }

  async function responderModelos(modelos: string[]): Promise<void> {
    http.expectOne(MODELOS).flush({ modelos });
    await atualizar();
  }

  async function testarEndereco(endereco: string): Promise<void> {
    const campo = raiz().querySelector<HTMLInputElement>('#endereco');
    if (campo) {
      campo.value = endereco;
      campo.dispatchEvent(new Event('input'));
    }
    raiz().querySelector('form')?.dispatchEvent(new Event('submit'));
    await atualizar();
  }

  it('testa ao abrir e avisa quando o modelo é pequeno', async () => {
    await abrir('gemma-4-e4b');
    expect(texto()).toContain('Testando a conexão');
    await responderModelos(['gemma-4-e4b', 'gemma-4-12b']);
    expect(texto()).toContain('Conectado: 2 modelos disponíveis');
    expect(texto()).toContain('menos de 7 bilhões');
  });

  it('salva o endereço, mantém o modelo e testa de novo', async () => {
    await abrir('gemma-4-12b');
    await responderModelos(['gemma-4-12b']);
    await testarEndereco('http://10.0.0.2:1234/v1/');
    const pedido = http.expectOne({ method: 'PUT', url: CONFIGURACAO });
    expect(pedido.request.body).toEqual({
      endereco: 'http://10.0.0.2:1234/v1/',
      modelo: 'gemma-4-12b',
    });
    pedido.flush({ endereco: 'http://10.0.0.2:1234/v1', modelo: 'gemma-4-12b' });
    await atualizar();
    await responderModelos(['outro']);
    expect(raiz().querySelector<HTMLInputElement>('#endereco')?.value).toBe(
      'http://10.0.0.2:1234/v1',
    );
    expect(texto()).toContain('gemma-4-12b não está neste servidor');
  });

  it('mostra o que fazer sem conexão e deixa testar outra vez o mesmo endereço', async () => {
    await abrir();
    http.expectOne(MODELOS).flush({ detail: 'Abra o LM Studio' }, { status: 502, statusText: 'x' });
    await atualizar();
    expect(texto()).toContain('Abra o LM Studio');
    expect(texto()).not.toContain('Conectado');

    await testarEndereco(ENDERECO);
    http.expectOne({ method: 'PUT', url: CONFIGURACAO }).flush({ endereco: ENDERECO });
    await atualizar();
    await responderModelos([]);
    expect(texto()).toContain('Baixe um modelo');
  });

  it('mostra por que o endereço foi recusado, sem perder o que foi digitado', async () => {
    await abrir();
    await responderModelos(['m']);
    await testarEndereco('ftp://x');
    http
      .expectOne({ method: 'PUT', url: CONFIGURACAO })
      .flush({ detail: 'Endereço inválido' }, { status: 400, statusText: 'x' });
    await atualizar();
    expect(texto()).toContain('Endereço inválido');
    expect(raiz().querySelector<HTMLInputElement>('#endereco')?.value).toBe('ftp://x');
  });

  it('escolher o modelo não testa a conexão de novo nem tira a lista da tela', async () => {
    await abrir();
    await responderModelos(['a-12b', 'b-12b']);
    tela.componentInstance['escolher']('b-12b');
    const pedido = http.expectOne({ method: 'PUT', url: CONFIGURACAO });
    expect(pedido.request.body).toEqual({ endereco: ENDERECO, modelo: 'b-12b' });
    pedido.flush({ endereco: ENDERECO, modelo: 'b-12b' });
    await atualizar();
    http.expectNone(MODELOS);
    expect(raiz().querySelector('p-select')?.textContent).toContain('b-12b');
    expect(texto()).toContain('Modelo b-12b salvo');
  });
});
