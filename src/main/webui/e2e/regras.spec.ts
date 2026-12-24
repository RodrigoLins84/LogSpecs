import { APIRequestContext, expect, Page, test } from '@playwright/test';

interface Item {
  id: string;
  prioridade?: string;
}
type Regras = Record<'regras' | 'cabecalhosInternos', Item[]>;

async function versaoAtual(request: APIRequestContext) {
  const [conjunto] = await (await request.get('/api/conjuntos')).json();
  const versoes = `/api/conjuntos/${conjunto.id}/versoes`;
  const { numero } = conjunto.versaoAtual as { numero: number };
  const obter = async (n: number) =>
    (await (await request.get(`${versoes}/${n}`)).json()).regras as Regras;
  return { numero, obter };
}

/** Blocos do item aberto, sem os oferecidos ao lado. */
const blocos = (page: Page) => page.locator('.blocklySvg .blocklyBlockCanvas');
/** @param nome o que o leitor de tela anuncia, como "prioridade: alta" */
const campo = (page: Page, nome: string) => blocos(page).getByLabel(nome, { exact: true });
const problemas = (page: Page) => page.getByRole('list', { name: 'Problemas neste item' });

async function abrir(page: Page, aba?: string, item?: RegExp) {
  if (!page.url().endsWith('/regras')) {
    await page.goto('/regras');
  }
  if (aba) {
    await page.getByRole('tab', { name: aba }).click();
    await expect(page.getByRole('region', { name: aba })).toBeVisible();
  }
  if (item) {
    await page.locator('.lista').getByRole('option', { name: item }).click();
  }
  await expect(page.locator('.blocklySvg').first()).toBeVisible();
}

async function escolherNaLista(page: Page, atual: string, nova: string) {
  await campo(page, atual).click();
  await page.locator('.blocklyDropDownDiv').getByRole('option', { name: nova }).click();
}

async function escrever(page: Page, atual: string, novo: string) {
  await campo(page, atual).click();
  await page.locator('.blocklyHtmlInput').fill(novo);
  await page.keyboard.press('Enter');
}

/** Do painel de blocos até um ponto da área de trabalho. */
async function arrastar(page: Page, texto: string, x: number, y: number) {
  const origem = await page
    .locator('.blocklyFlyout')
    .getByText(texto, { exact: true })
    .first()
    .boundingBox();
  if (!origem) {
    throw new Error(`O bloco "${texto}" não está no painel`);
  }
  await page.mouse.move(origem.x + 3, origem.y + 5);
  await page.mouse.down();
  await page.mouse.move(x, y, { steps: 12 });
  await page.mouse.up();
}

test('mudar uma prioridade e salvar altera só esse campo', async ({ page, request }) => {
  const externos: string[] = [];
  page.on('request', (r) => {
    if (!/^(data:|blob:|http:\/\/127\.0\.0\.1[:/])/.test(r.url())) {
      externos.push(r.url());
    }
  });
  const { numero, obter } = await versaoAtual(request);
  await abrir(page, 'Regras', /Mudança de estado da interface/);
  await expect(page.getByRole('button', { name: 'Salvar' })).toBeDisabled();
  await escolherNaLista(page, 'prioridade: normal', 'baixa');
  await page.getByRole('textbox', { name: 'Comentário da versão' }).fill('Menos urgente');
  await page.getByRole('button', { name: 'Salvar' }).click();
  await expect(page.getByText(`Versão ${numero + 1} salva.`)).toBeVisible();

  const esperado = await obter(numero);
  const regra = esperado.regras.find((r) => r.id === 'estado_interface');
  expect(regra?.prioridade).toBe('normal');
  Object.assign(regra ?? {}, { prioridade: 'baixa' });
  expect(await obter(numero + 1)).toEqual(esperado);

  // A versão anterior continua no histórico, abre só para leitura e pode voltar.
  await page.getByRole('button', { name: /Abrir o histórico/ }).click();
  await expect(page.getByRole('dialog')).toContainText('Menos urgente');
  await page.getByRole('button', { name: `Abrir a versão ${numero}`, exact: true }).click();
  await expect(page.getByText(/só para leitura/)).toBeVisible();
  await expect(page.locator('.blocklyFlyout')).toHaveCount(0);
  await page.getByRole('button', { name: 'Usar esta versão' }).click();
  await page.getByRole('button', { name: 'Salvar' }).click();
  await expect(page.getByText(`Versão ${numero + 2} salva.`)).toBeVisible();
  expect(await obter(numero + 2)).toEqual(await obter(numero));
  expect(externos).toEqual([]);
});

test('abrir todos os itens não muda nada', async ({ page }) => {
  await abrir(page);
  for (const aba of ['Regras', 'Cabeçalhos internos', 'Agrupamentos', 'Heartbeats', 'Rajadas']) {
    await abrir(page, aba);
    const itens = page.getByRole('region', { name: aba }).getByRole('option');
    const quantos = await itens.count();
    expect(quantos, aba).toBeGreaterThan(0);
    for (let i = 0; i < quantos; i++) {
      await itens.nth(i).click();
      await expect(blocos(page).locator('.blocklyDraggable').first()).toBeVisible();
    }
  }
  await expect(page.getByRole('button', { name: 'Salvar' })).toBeDisabled();
  await expect(problemas(page)).toHaveCount(0);
});

test('o erro de validação aparece no bloco, na lista e na aba', async ({ page }) => {
  await abrir(page, 'Regras', /Leitura de GPIO/);
  await escrever(page, 'Editar nome da variável: pino', 'valor');
  await expect(problemas(page)).toContainText('A variável "valor" já foi usada neste padrão');
  await expect(blocos(page).locator('.blocklyIconGroup')).toHaveCount(1);
  await expect(page.getByRole('option', { name: 'Leitura de GPIO, com erro' })).toBeVisible();
  // O heartbeat que separa por pino também perde a variável.
  await expect(page.getByRole('tab', { name: 'Heartbeats (1 com erro)' })).toBeVisible();
  await expect(page.getByRole('button', { name: 'Salvar' })).toBeDisabled();

  await abrir(page, 'Heartbeats');
  await expect(campo(page, 'variáveis que separam as séries: pino (não existe)')).toBeVisible();
  await expect(problemas(page)).toContainText('Não existe a variável "pino"');
});

test('um bloco incompatível não encaixa, e solto não se perde em silêncio', async ({ page }) => {
  await abrir(page, 'Cabeçalhos internos', /kernel/);
  const espaco = await blocos(page).getByText('espaço', { exact: true }).last().boundingBox();
  if (!espaco) {
    throw new Error('Falta o bloco de espaço');
  }
  // O nível no meio do padrão: não encaixa.
  await arrastar(page, 'nível', espaco.x + 3, espaco.y + 5);
  await expect(problemas(page)).toContainText('Este bloco está solto');
  await expect(page.getByRole('button', { name: 'Salvar' })).toBeDisabled();

  // O bloco solto continua lá depois de abrir outro item.
  await abrir(page, 'Cabeçalhos internos', /jboss/);
  await expect(problemas(page)).toHaveCount(0);
  await abrir(page, 'Cabeçalhos internos', /kernel/);
  await problemas(page)
    .getByRole('button', { name: /Este bloco está solto/ })
    .click();
  await page.keyboard.press('Delete');
  await expect(problemas(page)).toHaveCount(0);
  await expect(page.getByText('Mudanças não salvas')).toHaveCount(0);

  // Um elemento do padrão no mesmo lugar encaixa.
  const lugar = await blocos(page).getByText('espaço', { exact: true }).last().boundingBox();
  await arrastar(page, 'texto', (lugar?.x ?? 0) + 3, (lugar?.y ?? 0) + 28);
  await expect(problemas(page)).not.toContainText('solto');
  await expect(problemas(page)).toContainText('Texto:');
});

test('as listas dos blocos acompanham o que foi criado nas outras abas', async ({ page }) => {
  await abrir(page, 'Cabeçalhos internos');
  await page.getByRole('button', { name: 'Novo cabeçalho' }).click();
  await escrever(page, 'Editar id: novo_cabecalho', 'meu_app');
  await expect(page.getByRole('option', { name: 'meu_app' })).toBeVisible();
  await abrir(page, 'Regras', /Leitura de GPIO/);
  await escolherNaLista(page, 'cabeçalho interno: jboss', 'meu_app');
  await expect(campo(page, 'cabeçalho interno: meu_app')).toBeVisible();

  await page.getByRole('menuitem', { name: 'Análises', exact: true }).click();
  await page.getByRole('button', { name: 'Cancelar' }).click();
  await expect(page).toHaveURL(/\/regras$/);
  await expect(campo(page, 'cabeçalho interno: meu_app')).toBeVisible();
  await page.getByRole('menuitem', { name: 'Análises', exact: true }).click();
  await page.getByRole('button', { name: 'Descartar', exact: true }).last().click();
  await expect(page).toHaveURL(/\/analises$/);
});
