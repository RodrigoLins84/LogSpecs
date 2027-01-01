import { TestBed } from '@angular/core/testing';

import { Tema } from './tema';

describe('Tema', () => {
  const raiz = document.documentElement;
  let sistema: EventTarget & { matches: boolean };

  beforeEach(() => {
    localStorage.clear();
    sistema = Object.assign(new EventTarget(), { matches: false });
    vi.spyOn(window, 'matchMedia').mockReturnValue(sistema as MediaQueryList);
  });

  afterEach(() => {
    vi.restoreAllMocks();
    localStorage.clear();
    raiz.classList.remove('escuro');
  });

  function criar(): Tema {
    const tema = TestBed.inject(Tema);
    TestBed.tick();
    return tema;
  }

  it('sem escolha, acompanha o sistema, mesmo quando ele muda', () => {
    expect(criar().escolha()).toBe('sistema');
    expect(raiz.classList).not.toContain('escuro');
    sistema.matches = true;
    sistema.dispatchEvent(new Event('change'));
    TestBed.tick();
    expect(raiz.classList).toContain('escuro');
  });

  it('a escolha vale mais que o sistema e fica guardada', () => {
    sistema.matches = true;
    const tema = criar();
    tema.escolher('claro');
    TestBed.tick();
    expect(raiz.classList).not.toContain('escuro');
    expect(localStorage.getItem('logspec.tema')).toBe('claro');
  });

  it('abre com a escolha guardada', () => {
    localStorage.setItem('logspec.tema', 'escuro');
    expect(criar().escolha()).toBe('escuro');
    expect(raiz.classList).toContain('escuro');
  });

  it('ignora um valor guardado que não conhece', () => {
    localStorage.setItem('logspec.tema', 'roxo');
    expect(criar().escolha()).toBe('sistema');
  });
});
