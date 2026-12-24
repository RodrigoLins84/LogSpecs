import { expect, Page } from '@playwright/test';

/** Blocos do item aberto, sem os oferecidos ao lado. */
export const blocos = (page: Page) => page.locator('.blocklySvg .blocklyBlockCanvas');
/** @param nome o que o leitor de tela anuncia, como "prioridade: alta" */
export const campo = (page: Page, nome: string) => blocos(page).getByLabel(nome, { exact: true });
export const problemas = (page: Page) => page.getByRole('list', { name: 'Problemas neste item' });

export async function abrir(page: Page, aba?: string, item?: RegExp) {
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

export async function escolherNaLista(page: Page, atual: string, nova: string) {
  await campo(page, atual).click();
  const lista = page.locator('.blocklyDropDownDiv');
  await lista.getByRole('option', { name: nova }).click();
  // Enquanto ela some, um clique só a fecharia.
  await expect(lista).toBeHidden();
}

export async function escrever(page: Page, atual: string, novo: string) {
  await campo(page, atual).click();
  await page.locator('.blocklyHtmlInput').fill(novo);
  await page.keyboard.press('Enter');
}

/** Do painel de blocos até um ponto da área de trabalho. */
export async function arrastar(page: Page, texto: string, x: number, y: number) {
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
