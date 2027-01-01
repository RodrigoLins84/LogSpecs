import { expect, Locator, Page, test } from '@playwright/test';

import { receber } from './apoio';

const ATAQUE =
  '<script>window.invadido = true</script><img src=x onerror="window.invadido = true">';
const JAVA = 'standalone.sh[10]:';

const LINHAS = [
  'Sep  7 10:00:00 orangepi app: antiga',
  'Sep  9 09:59:59 orangepi app: antes',
  `Sep  9 10:00:00 orangepi app: ${ATAQUE}`,
  `Sep  9 10:00:01 orangepi ${JAVA} 10:00:01,000 ERROR [a.B] (t1) Falhou: java.lang.IllegalStateException: x`,
  `Sep  9 10:00:01 orangepi ${JAVA} #011at a.B.c(B.java:1)`,
  'Sep  9 10:05:00 orangepi app: no fim',
  'Sep  9 10:05:01 orangepi app: depois',
];

const legenda = (page: Page) => page.getByRole('region', { name: 'Legenda' });
const linhas = (page: Page) => page.locator('app-log tbody tr');

test('lê um período do log, com a legenda, o detalhe e o reprocessamento', async ({
  page,
  request,
}) => {
  await receber(request, 'syslog_painel', LINHAS);
  await page.goto('/logs');
  const doLog = page.getByRole('row', { name: /syslog_painel/ });
  await expect(doLog).toContainText('07/09/2026 10:00:00 a 09/09/2026 10:05:01');

  // Abre o último dia com linhas. A última recebida ainda espera a seguinte.
  await doLog.getByRole('link', { name: 'syslog_painel' }).click();
  await expect(legenda(page)).toContainText('Não processada: 1');
  await expect(legenda(page)).toContainText('Processada: 2');
  await expect(legenda(page)).toContainText('Processada, sem regra compatível: 3');
  await expect(legenda(page)).toContainText('Total no período: 6 linhas');
  const severidades = page.getByRole('region', { name: 'Linhas por severidade' });
  await expect(severidades).toContainText('Erro: 2');
  await expect(severidades).toContainText('Informação: 3');
  await expect(severidades).toContainText('Sem severidade: 1');
  await expect(linhas(page)).toHaveCount(6);

  // Os horários exatos do início e do fim entram.
  await page.getByLabel('Data inicial').fill('2026-09-09T10:00:00');
  await page.getByLabel('Data final').fill('2026-09-09T10:05:00');
  await page.getByRole('button', { name: 'Mostrar' }).click();
  await expect(linhas(page)).toHaveCount(4);
  await expect(linhas(page).first()).toContainText(ATAQUE);
  await expect(linhas(page).last()).toContainText('no fim');
  await expect(legenda(page)).toContainText('Total no período: 4 linhas');
  expect(await page.evaluate(() => 'invadido' in window)).toBe(false);

  // O período e os filtros sobrevivem a recarregar.
  await page.locator('p-multiselect[name=situacao]').click();
  await page.getByRole('option', { name: 'Processada', exact: true }).click();
  await page.keyboard.press('Escape');
  await page.locator('p-multiselect[name=severidade]').click();
  await page.getByRole('option', { name: 'Erro', exact: true }).click();
  await page.keyboard.press('Escape');
  await page.getByRole('button', { name: 'Mostrar' }).click();
  await expect(linhas(page)).toHaveCount(2);
  await page.getByLabel('Texto na linha').fill('at a.B');
  await page.getByRole('button', { name: 'Mostrar' }).click();
  await expect(linhas(page)).toHaveCount(1);
  await page.reload();
  await expect(linhas(page)).toHaveCount(1);
  await expect(page.getByLabel('Data inicial')).toHaveValue(/^2026-09-09T10:00/);
  await expect(page.getByLabel('Texto na linha')).toHaveValue('at a.B');
  await expect(page.locator('p-multiselect[name=severidade]')).toContainText('Erro');
  // A legenda continua contando o período inteiro.
  await expect(legenda(page)).toContainText('Total no período: 4 linhas');

  await page.getByRole('button', { name: 'Abrir a linha 5' }).click();
  const detalhe = page.getByRole('dialog', { name: 'Detalhe da linha' });
  await expect(detalhe).toContainText('Exceção Java com stack trace');
  await expect(detalhe).toContainText('2 linhas do evento');
  await expect(detalhe.getByRole('region', { name: 'Linhas do evento' })).toContainText('Falhou');
  await page.keyboard.press('Escape');
  await expect(detalhe).toBeHidden();

  await page.getByRole('button', { name: 'Reprocessar período' }).click();
  await page.getByRole('button', { name: 'Reprocessar', exact: true }).click();
  await expect(page.getByText(/Reprocessando 4 linhas, de 09\/09\/2026 10:00:00/)).toBeVisible();
  await expect(legenda(page)).toContainText('Processada: 2');
  await expect(legenda(page)).toContainText('Não processada: 0');

  await page.getByRole('button', { name: 'Criar análise do período' }).click();
  await expect(page).toHaveURL(/\/analises\/[0-9a-f-]{36}/);
  await expect(
    page.getByText(/syslog_painel, 2026-09-09 10:00:00 a 2026-09-09 10:05:00/),
  ).toBeVisible();
  const analise = new URL(page.url()).pathname.split('/')[2];
  await expect(async () => {
    const resposta = await request.get(`/api/analises/${analise}`);
    expect((await resposta.json()).situacao).toBe('CONCLUIDA');
  }).toPass();
  expect((await request.delete(`/api/analises/${analise}`)).status()).toBe(204);
});

test('um período longo aparece em páginas de 24 horas', async ({ page, request }) => {
  const id = await receber(request, 'syslog_paginas', LINHAS);
  await page.goto(`/logs/${id}?de=2026-09-07T10:00:00&ate=2026-09-09T10:05:01`);
  const paginas = page.getByRole('navigation', { name: 'Páginas de 24 horas' });
  await expect(paginas).toContainText('Página 1 de 3');
  await expect(legenda(page)).toContainText('Total no período: 7 linhas');
  await expect(linhas(page)).toHaveCount(1);

  const seguinte = page.getByRole('button', { name: '24 horas seguintes' });
  await seguinte.click();
  await expect(paginas).toContainText('08/09/2026 10:00:00 a 09/09/2026 09:59:59');
  await expect(linhas(page)).toHaveCount(1);
  await expect(linhas(page)).toContainText('antes');
  await seguinte.click();
  await expect(linhas(page)).toHaveCount(5);
  await expect(seguinte).toBeDisabled();
  await page.reload();
  await expect(paginas).toContainText('Página 3 de 3');
});

test('a barra lateral troca de log', async ({ page, request }) => {
  const primeiro = await receber(request, 'syslog_lateral_a', LINHAS);
  await receber(request, 'syslog_lateral_b', LINHAS.slice(0, 1));
  // A página inicial abre um dos logs que já receberam linhas.
  await page.goto('/');
  await expect(page).toHaveURL(/\/logs\/[0-9a-f-]{36}\?de=/);
  await page.getByRole('menuitem', { name: 'Configurações', exact: true }).click();
  await expect(page.getByRole('menuitem', { name: 'Configurações do LLM' })).toBeVisible();
  if (process.env['FOTO']) await page.screenshot({ path: process.env['FOTO'] });
  await page.getByRole('menuitem', { name: 'Sumário dos logs' }).click();
  await expect(page).toHaveURL(/\/logs$/);

  await page.goto(`/logs/${primeiro}`);
  await expect(linhas(page)).toHaveCount(6);
  const lateral = page.getByRole('navigation', { name: 'Logs disponíveis' });
  const a = lateral.getByRole('link', { name: 'syslog_lateral_a' });
  const b = lateral.getByRole('link', { name: 'syslog_lateral_b' });
  await expect(a).toHaveAttribute('aria-current', 'page');
  await expect(a).toContainText('7 linhas');
  const [menu, conteudo] = [await lateral.boundingBox(), await legenda(page).boundingBox()];
  expect((menu?.x ?? 0) + (menu?.width ?? 0)).toBeLessThan(conteudo?.x ?? 0);

  await b.click();
  await expect(b).toHaveAttribute('aria-current', 'page');
  await expect(linhas(page)).toHaveCount(1);
  await expect(linhas(page)).toContainText('antiga');

  // Em tela estreita fica em cima, sem rolagem para o lado.
  await page.setViewportSize({ width: 500, height: 900 });
  const [emCima, abaixo] = [await lateral.boundingBox(), await legenda(page).boundingBox()];
  expect(emCima?.y ?? 0).toBeLessThan(abaixo?.y ?? 0);
});

for (const tema of ['light', 'dark'] as const) {
  test(`a legenda é legível no tema ${tema}, e sem distinguir cores`, async ({ page, request }) => {
    const id = await receber(request, `syslog_${tema}`, LINHAS);
    await page.emulateMedia({ colorScheme: tema });
    await page.goto(`/logs/${id}`);
    const itens = legenda(page).locator('.p-tag');
    await expect(itens).toHaveCount(3);
    const marcas = linhas(page).locator('app-situacao-da-linha .p-tag');
    await expect(marcas).toHaveCount(6);

    // Sem as cores, restam o texto e um ícone diferente para cada situação.
    const icones = await itens.locator('.pi').evaluateAll((i) => i.map((e) => e.className));
    expect(new Set(icones).size).toBe(3);
    await expect(marcas.locator('.pi')).toHaveCount(6);

    for (const etiqueta of [...(await itens.all()), ...(await marcas.all())]) {
      expect(await contraste(etiqueta), (await etiqueta.textContent()) ?? '').toBeGreaterThan(4.5);
    }
  });
}

/** Razão de contraste da WCAG entre o texto e o fundo, que pode ser translúcido. */
function contraste(etiqueta: Locator): Promise<number> {
  return etiqueta.evaluate((elemento) => {
    const tela = document.createElement('canvas').getContext('2d', { willReadFrequently: true });
    if (!tela) {
      throw new Error('sem canvas');
    }
    const pintar = (...cores: string[]) => {
      tela.clearRect(0, 0, 1, 1);
      for (const cor of cores) {
        tela.fillStyle = cor;
        tela.fillRect(0, 0, 1, 1);
      }
      const [r, g, b] = [...tela.getImageData(0, 0, 1, 1).data].slice(0, 3).map((c) => {
        const v = c / 255;
        return v <= 0.04045 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4;
      });
      return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    };
    const pagina = getComputedStyle(document.body).backgroundColor;
    const { color, backgroundColor } = getComputedStyle(elemento);
    const fundo = pintar(pagina, backgroundColor);
    const texto = pintar(pagina, backgroundColor, color);
    return (Math.max(fundo, texto) + 0.05) / (Math.min(fundo, texto) + 0.05);
  });
}
