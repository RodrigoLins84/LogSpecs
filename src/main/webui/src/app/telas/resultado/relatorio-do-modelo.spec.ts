import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { RelatorioDescritivo } from '../../api/models';
import { Assistente } from '../../compartilhado/assistente';
import { RelatorioDoModelo } from './relatorio-do-modelo';

const ENDERECO = '/api/analises/a1/relatorio-descritivo';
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
    vi.useFakeTimers();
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
    await passar(0);
    consulta().flush({ situacao: 'NENHUM' });
    await passar(0);
  });

  afterEach(() => {
    http.verify();
    vi.useRealTimers();
  });

  const consulta = () => http.expectOne({ url: ENDERECO, method: 'GET' });
  const passar = async (ms: number) => {
    tela.detectChanges();
    await vi.advanceTimersByTimeAsync(ms);
    tela.detectChanges();
  };

  async function gerar(nome = 'Gerar relatório') {
    botao(nome)?.click();
    tela.detectChanges();
    http.expectOne({ url: ENDERECO, method: 'POST' }).flush({ situacao: 'EM_ANDAMENTO' });
    await passar(0);
  }

  it('pergunta até ficar pronto e mostra o relatório como texto, com o aviso', async () => {
    await gerar();
    expect(botao('Gerar relatório')?.disabled).toBe(true);
    await passar(2000);
    consulta().flush({ situacao: 'EM_ANDAMENTO' });
    await passar(2000);
    consulta().flush({ situacao: 'PRONTO', relatorio: RELATORIO });
    await passar(5000);
    expect(raiz().querySelector('.texto')?.textContent).toBe(ATAQUE);
    expect(raiz().querySelector('img, b')).toBeNull();
    expect(texto()).toContain('Escrito por gemma em 27/12/2026');
    expect(texto()).toContain('Pode conter erros');
    expect(texto()).toContain('parou antes de terminar');
  });

  it('uma falha ao gerar de novo não perde o relatório gravado', async () => {
    tela.componentRef.setInput('gravado', { ...RELATORIO, texto: 'o anterior' });
    tela.detectChanges();
    await gerar('Gerar de novo');
    await passar(2000);
    consulta().flush({ situacao: 'FALHOU', erro: 'Sem conexão com o LM Studio' });
    await passar(5000);
    expect(texto()).toContain('Sem conexão com o LM Studio');
    expect(texto()).toContain('o anterior');
    expect(botao('Gerar de novo')?.disabled).toBe(false);
  });

  it('recusado, explica e não fica esperando', async () => {
    botao('Gerar relatório')?.click();
    http
      .expectOne({ url: ENDERECO, method: 'POST' })
      .flush({ detail: 'Já está escrevendo' }, { status: 409, statusText: 'x' });
    await passar(5000);
    expect(texto()).toContain('Já está escrevendo');
    expect(botao('Gerar relatório')?.disabled).toBe(false);
  });

  it('cancelar avisa o servidor; sair da tela só para de perguntar', async () => {
    await gerar();
    botao('Cancelar')?.click();
    http.expectOne({ url: ENDERECO, method: 'DELETE' }).flush(null);
    await passar(5000);
    expect(botao('Cancelar')).toBeUndefined();

    await gerar();
    tela.destroy();
    await vi.advanceTimersByTimeAsync(5000);
  });

  it('ao voltar para a tela, retoma a espera, mesmo com uma consulta sem resposta', async () => {
    tela.componentRef.setInput('analiseId', 'a2');
    await passar(0);
    const outra = '/api/analises/a2/relatorio-descritivo';
    http.expectOne(outra).flush({ situacao: 'EM_ANDAMENTO' });
    await passar(2000);
    expect(botao('Cancelar')).toBeDefined();
    http.expectOne(outra).flush(null, { status: 500, statusText: 'x' });
    await passar(2000);
    expect(botao('Cancelar')).toBeDefined();
    http.expectOne(outra).flush({ situacao: 'NENHUM' });
    await passar(5000);
    expect(botao('Cancelar')).toBeUndefined();
    expect(texto()).toContain('se perdeu porque o logspec reiniciou');
  });

  it('sem o LM Studio, desativa o botão com o motivo, mas mostra o gravado', async () => {
    tela.componentRef.setInput('gravado', { ...RELATORIO, texto: 'o anterior' });
    motivo.set('Abra o LM Studio');
    await passar(0);
    expect(botao('Gerar de novo')?.disabled).toBe(true);
    expect(texto()).toContain('Abra o LM Studio');
    expect(texto()).toContain('o anterior');
  });
});
