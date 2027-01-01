import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Title } from '@angular/platform-browser';
import { Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';

import { App } from './app';
import { appConfig } from './app.config';

describe('App', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({
      providers: [...appConfig.providers, provideHttpClientTesting()],
    }),
  );

  it('mostra o menu com as telas', async () => {
    const tela = TestBed.createComponent(App);
    await tela.whenStable();
    const marca = (tela.nativeElement as HTMLElement).querySelector('header .marca');
    expect(marca?.textContent?.trim()).toBe('LogSpecs');
    const links = [...(tela.nativeElement as HTMLElement).querySelectorAll('p-menubar a[href]')];
    expect(links.map((a) => [a.textContent?.trim(), a.getAttribute('href')])).toEqual([
      ['Log', '/'],
      ['Análises', '/analises'],
      ['Regras', '/regras'],
      ['Sumário dos logs', '/logs'],
      ['Tipos de log', '/tipos-de-log'],
      ['Cadastro de logs', '/cadastro-de-logs'],
      ['Nova análise', '/analises/nova'],
      ['Configurações do LLM', '/configuracoes'],
    ]);
  });

  it.each([
    ['/', '/', 'Log'],
    ['/analises', '/analises', 'Análises'],
    ['/analises/nova', '/analises/nova', 'Nova análise'],
    ['/analises/123', '/analises/123', 'Resultado'],
    ['/logs', '/logs', 'Sumário dos logs'],
    ['/logs/123', '/logs/123', 'Log'],
    ['/regras', '/regras', 'Regras'],
    ['/tipos-de-log', '/tipos-de-log', 'Tipos de log'],
    ['/cadastro-de-logs', '/cadastro-de-logs', 'Cadastro de logs'],
    ['/configuracoes', '/configuracoes', 'Configurações do LLM'],
    ['/nao-existe', '/', 'Log'],
  ])('%s abre %s com o título %s', async (endereco, destino, titulo) => {
    const navegacao = await RouterTestingHarness.create(endereco);
    expect(TestBed.inject(Router).url).toBe(destino);
    expect(navegacao.routeNativeElement?.querySelector('h1')?.textContent).toBe(titulo);
    expect(TestBed.inject(Title).getTitle()).toBe(`${titulo} · logspec`);
  });
});
