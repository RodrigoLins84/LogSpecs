import { expect, Page, test } from '@playwright/test';

/** O fundo da página, o esquema de cores e um componente do PrimeNG mudam juntos. */
const escuro = (page: Page) =>
  page.evaluate(() => {
    const claridade = (seletor: string) => {
      const tela = document.createElement('canvas').getContext('2d')!;
      tela.fillStyle = getComputedStyle(document.querySelector(seletor)!).backgroundColor;
      tela.fillRect(0, 0, 1, 1);
      return tela.getImageData(0, 0, 1, 1).data[0];
    };
    const esquema = getComputedStyle(document.documentElement).colorScheme;
    return [claridade('body') < 128, claridade('.p-menubar') < 128, esquema === 'dark'];
  });

async function escolher(page: Page, nome: string) {
  await page.getByRole('combobox', { name: 'Tema' }).click();
  await page.getByRole('option', { name: nome }).click();
}

test('o tema escolhido vale mais que o do sistema e continua ao recarregar', async ({ page }) => {
  const [SIM, NAO] = [Array(3).fill(true), Array(3).fill(false)];
  await page.emulateMedia({ colorScheme: 'light' });
  await page.goto('/regras');
  await expect.poll(() => escuro(page)).toEqual(NAO);

  await escolher(page, 'Escuro');
  await expect.poll(() => escuro(page)).toEqual(SIM);
  await page.reload();
  await expect(page.getByRole('combobox', { name: 'Tema' })).toContainText('Escuro');
  await expect.poll(() => escuro(page)).toEqual(SIM);

  await page.emulateMedia({ colorScheme: 'dark' });
  await escolher(page, 'Claro');
  await expect.poll(() => escuro(page)).toEqual(NAO);
  await escolher(page, 'Sistema');
  await expect.poll(() => escuro(page)).toEqual(SIM);
  await page.emulateMedia({ colorScheme: 'light' });
  await expect.poll(() => escuro(page)).toEqual(NAO);
});
