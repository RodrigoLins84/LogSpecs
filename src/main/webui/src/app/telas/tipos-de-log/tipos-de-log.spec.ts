import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { providePrimeNG } from 'primeng/config';

import { TiposDeLog } from './tipos-de-log';

const TIPO = {
  id: 't1',
  nome: 'Placas',
  descricao: 'Orange Pi em campo',
  conjunto: { id: 'c1', nome: 'Orange Pi' },
  criadoEm: '2026-12-29T12:00:00Z',
};

describe('TiposDeLog', () => {
  let tela: ComponentFixture<TiposDeLog>;
  let http: HttpTestingController;
  const texto = () => (document.body.textContent ?? '').replace(/\s+/g, ' ');

  async function atualizar(): Promise<void> {
    for (let i = 0; i < 3; i++) {
      tela.detectChanges();
      await new Promise((r) => setTimeout(r));
    }
    tela.detectChanges();
  }

  async function clicar(nome: string): Promise<void> {
    const alvo = [...document.querySelectorAll('button')].find(
      (b) => (b.getAttribute('aria-label') ?? b.textContent?.trim()) === nome,
    );
    expect(alvo, nome).toBeTruthy();
    alvo?.click();
    await atualizar();
  }

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), providePrimeNG()],
    });
    http = TestBed.inject(HttpTestingController);
    tela = TestBed.createComponent(TiposDeLog);
    await atualizar();
    http.expectOne('/api/tipos-de-log').flush([TIPO]);
    await atualizar();
  });

  afterEach(() => {
    http.verify();
    tela.destroy();
  });

  it('altera um tipo a partir do que está gravado', async () => {
    expect(texto()).toContain('Orange Pi em campo');
    await clicar('Alterar o tipo Placas');
    http.expectOne('/api/conjuntos').flush([{ id: 'c1', nome: 'Orange Pi' }]);
    await atualizar();
    const nome = document.querySelector<HTMLInputElement>('#nome');
    expect(nome?.value).toBe('Placas');
    if (nome) {
      nome.value = 'Placas novas';
      nome.dispatchEvent(new Event('input'));
    }
    document.querySelector('form')?.dispatchEvent(new Event('submit'));
    const pedido = http.expectOne({ url: '/api/tipos-de-log/t1', method: 'PUT' });
    expect(pedido.request.body).toEqual({
      nome: 'Placas novas',
      descricao: 'Orange Pi em campo',
      conjuntoId: 'c1',
    });
    pedido.flush({ ...TIPO, nome: 'Placas novas' });
    await atualizar();
    http.expectOne('/api/tipos-de-log').flush([{ ...TIPO, nome: 'Placas novas' }]);
    await atualizar();
    expect(texto()).toContain('Tipo Placas novas salvo.');
  });

  it('diz quais logs impedem a exclusão', async () => {
    await clicar('Excluir o tipo Placas');
    await clicar('Excluir');
    http
      .expectOne({ url: '/api/tipos-de-log/t1', method: 'DELETE' })
      .flush({ detail: 'Um log usa este tipo: syslog (pi)' }, { status: 409, statusText: 'x' });
    await atualizar();
    http.expectOne('/api/tipos-de-log').flush([TIPO]);
    await atualizar();
    expect(texto()).toContain('Um log usa este tipo: syslog (pi)');
    expect(texto()).toContain('Orange Pi em campo');
  });
});
