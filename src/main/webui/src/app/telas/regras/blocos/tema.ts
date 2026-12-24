import * as Blockly from 'blockly/core';

/** Cores com contraste de ao menos 4,5:1 com o texto branco dos blocos, no tema claro e no escuro. */
const ESTILOS: Record<string, string> = {
  raiz: '#334155',
  condicao: '#6d28d9',
  fixo: '#0f766e',
  variavel: '#1d4ed8',
  opcional: '#9d174d',
  relatorio: '#9a3412',
};

/** O fundo usa as variáveis do PrimeNG, então acompanha o tema da página. */
export function tema(): Blockly.Theme {
  return Blockly.Theme.defineTheme('logspec', {
    name: 'logspec',
    base: Blockly.Themes.Classic,
    blockStyles: Object.fromEntries(
      Object.entries(ESTILOS).map(([nome, colourPrimary]) => [nome, { colourPrimary }]),
    ),
    componentStyles: {
      workspaceBackgroundColour: 'var(--p-content-background)',
      flyoutBackgroundColour: 'var(--p-content-hover-background)',
      flyoutForegroundColour: 'var(--p-text-color)',
      flyoutOpacity: 1,
      scrollbarColour: 'var(--p-text-muted-color)',
      insertionMarkerColour: 'var(--p-text-color)',
    },
    fontStyle: { family: 'system-ui, sans-serif', size: 11 },
  });
}
