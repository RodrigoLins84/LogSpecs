// O jsdom não implementa matchMedia, usado pelo menu do PrimeNG.
window.matchMedia ??= (media: string) =>
  Object.assign(new EventTarget(), {
    matches: false,
    media,
    onchange: null,
    addListener: () => undefined,
    removeListener: () => undefined,
  }) as MediaQueryList;

// Nem ResizeObserver, usado pelas abas.
window.ResizeObserver ??= class {
  observe(): void {
    // O jsdom não calcula tamanhos.
  }
  unobserve(): void {
    // Idem.
  }
  disconnect(): void {
    // Idem.
  }
};

// O jsdom não rola a página, e a lista do p-select rola até a opção escolhida.
Element.prototype.scrollIntoView ??= () => undefined;
