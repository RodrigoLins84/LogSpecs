import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';

import { LogDeMaquina } from '../../api/models';
import { Inicio } from './inicio';

@Component({ template: '' })
class Vazia {}

const log = (id: string, ultimoRecebimento?: string): LogDeMaquina => ({
  id,
  nome: id,
  maquina: 'orangepi',
  caminho: '/var/log/syslog',
  tipo: { id: 't1', nome: 'Placas' },
  criadoEm: '2026-12-29T12:00:00Z',
  ultimoRecebimento,
});

describe('Inicio', () => {
  async function abrir(logs: LogDeMaquina[]): Promise<RouterTestingHarness> {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([
          { path: '', component: Inicio },
          { path: 'logs/:id', component: Vazia },
        ]),
      ],
    });
    const navegacao = await RouterTestingHarness.create('/');
    TestBed.inject(HttpTestingController).expectOne('/api/logs').flush(logs);
    await navegacao.fixture.whenStable();
    return navegacao;
  }

  it('abre o primeiro log que já recebeu linhas', async () => {
    await abrir([log('a'), log('b', '2026-12-29T12:00:00Z'), log('c', '2026-12-30T12:00:00Z')]);
    expect(TestBed.inject(Router).url).toBe('/logs/b');
  });

  it('se nenhum recebeu, abre o primeiro', async () => {
    await abrir([log('a'), log('b')]);
    expect(TestBed.inject(Router).url).toBe('/logs/a');
  });

  it('sem logs, diz onde cadastrar', async () => {
    const navegacao = await abrir([]);
    expect(TestBed.inject(Router).url).toBe('/');
    const links = [...(navegacao.routeNativeElement?.parentElement?.querySelectorAll('p a') ?? [])];
    expect(links.map((a) => a.getAttribute('href'))).toEqual([
      '/cadastro-de-logs',
      '/analises/nova',
    ]);
  });
});
