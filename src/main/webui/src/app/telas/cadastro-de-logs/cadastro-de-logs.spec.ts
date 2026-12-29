import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { providePrimeNG } from 'primeng/config';

import { LogDeMaquina } from '../../api/models';
import { CadastroDeLogs } from './cadastro-de-logs';

const LOG: LogDeMaquina = {
  id: 'l1',
  nome: 'syslog_atanasio',
  maquina: '<b>orangepi</b>',
  caminho: '/var/log/syslog',
  tipo: { id: 't1', nome: 'Placas' },
  criadoEm: '2026-12-29T12:00:00Z',
};
const TIPO = {
  id: 't1',
  nome: 'Placas',
  conjunto: { id: 'c1', nome: 'Orange Pi' },
  criadoEm: '2026-12-29T12:00:00Z',
};

describe('CadastroDeLogs', () => {
  let tela: ComponentFixture<CadastroDeLogs>;
  let http: HttpTestingController;
  // As janelas ficam fora do elemento da tela.
  const texto = () => (document.body.textContent ?? '').replace(/\s+/g, ' ');
  const botao = (nome: string) =>
    [...document.querySelectorAll('button')].find(
      (b) => (b.getAttribute('aria-label') ?? b.textContent?.trim()) === nome,
    );

  async function atualizar(): Promise<void> {
    for (let i = 0; i < 3; i++) {
      tela.detectChanges();
      await new Promise((r) => setTimeout(r));
    }
    tela.detectChanges();
  }

  async function clicar(nome: string): Promise<void> {
    const alvo = botao(nome);
    expect(alvo, nome).toBeTruthy();
    alvo?.click();
    await atualizar();
  }

  function escrever(id: string, valor: string): void {
    const campo = document.querySelector<HTMLInputElement>('#' + id);
    expect(campo, id).toBeTruthy();
    if (campo) {
      campo.value = valor;
      campo.dispatchEvent(new Event('input'));
    }
  }

  async function responder(url: string, corpo: object, metodo = 'GET'): Promise<void> {
    http.expectOne({ url, method: metodo }).flush(corpo);
    await atualizar();
  }

  async function salvar(): Promise<void> {
    document.querySelector('form')?.dispatchEvent(new Event('submit'));
    await atualizar();
  }

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        providePrimeNG(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    tela = TestBed.createComponent(CadastroDeLogs);
    await atualizar();
    await responder('/api/logs', [LOG]);
  });

  afterEach(() => {
    http.verify();
    tela.destroy();
  });

  it('mostra os logs, com o que veio do cadastro como texto', () => {
    expect(texto()).toContain('syslog_atanasio');
    expect(texto()).toContain('<b>orangepi</b>');
    expect(texto()).toContain('Nunca');
  });

  it('aponta o campo recusado e mostra a chave uma vez só', async () => {
    await clicar('Novo log');
    await responder('/api/tipos-de-log', [TIPO]);
    escrever('nome', 'syslog_patio');
    escrever('maquina', 'orangepi');
    await salvar();
    expect(texto()).toContain('Escolha o tipo de log');
    http.expectNone('/api/logs');

    await escolherTipo();
    await salvar();
    http
      .expectOne({ url: '/api/logs', method: 'POST' })
      .flush({ detail: 'Já existe', campo: 'nome' }, { status: 409, statusText: 'x' });
    await atualizar();
    expect(document.querySelector('#ajuda-nome')?.textContent).toContain('Já existe');

    await salvar();
    const pedido = http.expectOne({ url: '/api/logs', method: 'POST' });
    expect(pedido.request.body).toEqual({
      nome: 'syslog_patio',
      maquina: 'orangepi',
      caminho: '/var/log/syslog',
      tipoId: 't1',
    });
    const novo = { ...LOG, id: 'l2', nome: 'syslog_patio', maquina: 'orangepi' };
    pedido.flush({ log: novo, chave: 'chave-secreta' });
    await atualizar();
    await responder('/api/logs', [LOG, novo]);
    expect(texto()).toContain('chave=chave-secreta');
    expect(texto()).toContain('/etc/logspec/syslog_patio.properties');

    await clicar('Já copiei a chave');
    await vi.waitFor(() => expect(texto()).not.toContain('chave-secreta'));
  });

  it('só troca a chave depois de confirmar', async () => {
    await clicar('Trocar a chave do log syslog_atanasio (<b>orangepi</b>)');
    expect(texto()).toContain('A atual deixa de valer na hora');
    await clicar('Trocar');
    await responder('/api/logs/l1/chave', { log: LOG, chave: 'outra-chave' }, 'POST');
    expect(texto()).toContain('chave=outra-chave');
  });

  async function escolherTipo(): Promise<void> {
    document.querySelector<HTMLElement>('p-select')?.click();
    await atualizar();
    const opcao = [...document.querySelectorAll<HTMLElement>('[role=option]')].find(
      (o) => o.textContent?.trim() === 'Placas',
    );
    expect(opcao).toBeTruthy();
    opcao?.click();
    await atualizar();
  }
});
