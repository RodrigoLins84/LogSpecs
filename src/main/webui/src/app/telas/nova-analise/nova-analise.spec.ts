import { HttpEventType, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { providePrimeNG } from 'primeng/config';

import { NovaAnalise } from './nova-analise';

const versao = (id: string, numero: number) => ({
  id,
  numero,
  criadoEm: '2026-09-08T12:00:00Z',
});

describe('NovaAnalise sem o formulário', () => {
  let http: HttpTestingController;
  let tela: ComponentFixture<NovaAnalise>;
  const texto = () => (tela.nativeElement as HTMLElement).textContent ?? '';

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    tela = TestBed.createComponent(NovaAnalise);
    tela.detectChanges();
  });

  it('mostra carregando e explica quando não há regras', async () => {
    expect(texto()).toContain('Carregando');
    http.expectOne('/api/conjuntos').flush([]);
    await new Promise((r) => setTimeout(r));
    tela.detectChanges();
    expect(texto()).toContain('Não há nenhum conjunto de regras');
  });

  it('explica o servidor parado e tenta de novo', async () => {
    http.expectOne('/api/conjuntos').error(new ProgressEvent('error'));
    await new Promise((r) => setTimeout(r));
    tela.detectChanges();
    expect(texto()).toContain('O servidor não respondeu');
    (tela.nativeElement as HTMLElement).querySelector<HTMLElement>('app-erro button')?.click();
    tela.detectChanges();
    http.expectOne('/api/conjuntos');
  });
});

describe('NovaAnalise', () => {
  let tela: ComponentFixture<NovaAnalise>;
  let http: HttpTestingController;
  const raiz = () => tela.nativeElement as HTMLElement;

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
    tela = TestBed.createComponent(NovaAnalise);
    tela.detectChanges();
    http
      .expectOne('/api/conjuntos')
      .flush([{ id: 'c1', nome: 'Orange Pi', criadoEm: '', versaoAtual: versao('v2', 2) }]);
    await atualizar();
    http.expectOne('/api/conjuntos/c1/versoes').flush([versao('v2', 2), versao('v1', 1)]);
    await atualizar();
  });

  afterEach(() => http.verify());

  async function atualizar(): Promise<void> {
    await new Promise((r) => setTimeout(r));
    tela.detectChanges();
  }

  async function escolher(...arquivos: File[]): Promise<void> {
    const campo = raiz().querySelector<HTMLInputElement>('input[type=file]');
    Object.defineProperty(campo, 'files', { value: arquivos, configurable: true });
    campo?.dispatchEvent(new Event('change'));
    await atualizar();
  }

  function nomes(): string[] {
    return [...raiz().querySelectorAll('.nome')].map((n) => n.textContent?.trim() ?? '');
  }

  function enviar(): void {
    raiz().querySelector('form')?.dispatchEvent(new Event('submit'));
    tela.detectChanges();
  }

  it('não envia sem arquivo e diz o que falta', () => {
    enviar();
    expect(raiz().textContent).toContain('Escolha ao menos um arquivo');
  });

  it('envia na ordem ajustada, com a versão mais nova, e abre o resultado', async () => {
    const navegar = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    await escolher(
      new File(['2'], 'syslog', { lastModified: 2 }),
      new File(['1'], 'syslog.1', { lastModified: 1 }),
    );
    expect(nomes()).toEqual(['1. syslog.1', '2. syslog']);

    raiz().querySelector<HTMLElement>('[aria-label="Subir syslog"]')?.click();
    await atualizar();
    expect(nomes()).toEqual(['1. syslog', '2. syslog.1']);

    enviar();
    const pedido = http.expectOne('/api/analises');
    const corpo = pedido.request.body as FormData;
    expect(corpo.getAll('arquivos').map((a) => (a as File).name)).toEqual(['syslog', 'syslog.1']);
    expect(corpo.get('versaoRegrasId')).toBe('v2');
    expect(corpo.get('dataReferencia')).toMatch(/^\d{4}-\d\d-\d\d$/);

    pedido.event({ type: HttpEventType.UploadProgress, loaded: 1, total: 2 });
    tela.detectChanges();
    expect(raiz().querySelector('p-progressbar')?.textContent).toContain('50%');
    pedido.flush({ id: 'a1' });
    expect(navegar).toHaveBeenCalledWith(['/analises', 'a1']);
  });

  it('mostra o motivo da recusa e deixa tentar de novo', async () => {
    await escolher(new File(['x'], 'syslog'));
    enviar();
    http
      .expectOne('/api/analises')
      .flush({ detail: 'Uma linha tem mais de 1 MB' }, { status: 400, statusText: 'x' });
    tela.detectChanges();
    expect(raiz().textContent).toContain('Uma linha tem mais de 1 MB');
    expect(nomes()).toEqual(['1. syslog']);
    enviar();
    http.expectOne('/api/analises');
  });
});
