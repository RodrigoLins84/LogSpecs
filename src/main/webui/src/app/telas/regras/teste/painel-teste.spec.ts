import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { providePrimeNG } from 'primeng/config';

import { PainelTeste } from './painel-teste';

const analise = (id: string, situacao: string) => ({
  id,
  situacao,
  dataReferencia: '2026-09-08',
  arquivos: [{ ordem: 0, nome: `${id}.log`, sha256: '', tamanho: 1 }],
  regras: { id: 'v', conjuntoId: 'c', conjunto: 'pi', numero: 1 },
  criadaEm: '2026-09-08T12:00:00Z',
});

describe('PainelTeste', () => {
  let tela: ComponentFixture<PainelTeste>;
  let http: HttpTestingController;
  const raiz = () => tela.nativeElement as HTMLElement;
  const texto = () => (raiz().textContent ?? '').replace(/\s+/g, ' ');

  async function atualizar(espera = 0): Promise<void> {
    await new Promise((r) => setTimeout(r, espera));
    tela.detectChanges();
    await new Promise((r) => setTimeout(r));
    tela.detectChanges();
  }

  async function clicar(nome: string): Promise<void> {
    const alvo = [...document.querySelectorAll('button')].find(
      (b) => b.textContent?.trim() === nome,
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
    tela = TestBed.createComponent(PainelTeste);
    tela.componentRef.setInput('texto', '');
    await atualizar();
  });

  afterEach(() => http.verify());

  it('traz as linhas não reconhecidas da análise concluída mais nova', async () => {
    await clicar('Trazer de uma análise');
    http
      .expectOne('/api/analises')
      .flush([analise('na-fila', 'NA_FILA'), analise('nova', 'CONCLUIDA')]);
    await atualizar();
    await clicar('Trazer linhas');
    http
      .expectOne('/api/analises/nova/linhas?naoReconhecidos=true')
      .flush({ linhas: ['a', 'b'], eventos: 2, total: 9 });
    await atualizar();
    expect(tela.componentInstance.texto()).toBe('a\nb');
    expect(texto()).toContain('Vieram os primeiros 2 de 9 eventos.');
    expect(document.querySelector('[role=dialog]')).toBeNull();
  });

  it('avisa quando não há eventos e mantém as linhas do painel', async () => {
    tela.componentRef.setInput('texto', 'minha linha');
    await clicar('Trazer de uma análise');
    http.expectOne('/api/analises').flush([analise('nova', 'CONCLUIDA')]);
    await atualizar();
    await clicar('Trazer linhas');
    http
      .expectOne('/api/analises/nova/linhas?naoReconhecidos=true')
      .flush({ linhas: [], eventos: 0, total: 0 });
    await atualizar();
    expect(document.body.textContent).toContain('Nenhum evento com esses filtros.');
    expect(tela.componentInstance.texto()).toBe('minha linha');
  });

  it('recusa mais de 500 linhas', async () => {
    tela.componentRef.setInput('texto', 'a\n'.repeat(501));
    await atualizar();
    expect(texto()).toContain('São 501 linhas, e o teste aceita até 500');
  });
});
