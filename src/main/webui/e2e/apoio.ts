import { expect, Page } from '@playwright/test';
import { join } from 'node:path';

export const LOG_DE_EXEMPLO = join(__dirname, '../../../../examples/syslog-orangepi.log');

interface Arquivo {
  name: string;
  mimeType: string;
  buffer: Buffer;
}

export function log(linhas: string[], name = 'syslog'): Arquivo {
  return { name, mimeType: 'text/plain', buffer: Buffer.from(linhas.join('\n') + '\n') };
}

/** Do formulário ao resultado, com o conjunto de exemplo. */
export async function analisar(page: Page, arquivo: string | Arquivo, espera = 10_000) {
  await page.goto('/analises/nova');
  await page.locator('input[type=file]').first().setInputFiles(arquivo);
  await page.getByRole('button', { name: 'Analisar' }).click();
  await expect(page).toHaveURL(/\/analises\/[0-9a-f-]{36}/);
  await expect(page.getByRole('heading', { name: 'Exige atenção' })).toBeVisible({
    timeout: espera,
  });
}

export function total(page: Page, texto: string) {
  return page.locator('app-eventos').getByText(texto, { exact: true });
}
