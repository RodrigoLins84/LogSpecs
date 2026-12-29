import { APIRequestContext, expect, Locator, Page, test } from '@playwright/test';

const ATAQUE =
  '<script>window.invadido = true</script><img src=x onerror="window.invadido = true">';
const JAVA = 'standalone.sh[10]:';

/** Cria um log com as regras de exemplo e envia as linhas como o enviador faria. */
async function receber(request: APIRequestContext, nome: string, linhas: string[]) {
  const conjuntos = (await (await request.get('/api/conjuntos')).json()) as {
    id: string;
    nome: string;
  }[];
  const tipo = await criar(request, '/api/tipos-de-log', {
    nome: `Tipo de ${nome}`,
    conjuntoId: conjuntos.find((c) => c.nome !== 'Zona de testes')?.id,
  });
  const { log, chave } = (await criar(request, '/api/logs', {
    nome,
    maquina: 'orangepi',
    caminho: '/var/log/syslog',
    tipoId: tipo['id'],
  })) as unknown as { log: { id: string }; chave: string };
  const resposta = await request.post('/api/recepcao/paginas', {
    headers: { Authorization: `Bearer ${chave}` },
    data: { dataReferencia: '2026-09-07T10:00:00', arquivo: '9f'.repeat(32), posicao: 1, linhas },
  });
  expect(resposta.status(), await resposta.text()).toBe(200);
  return log.id;
}

async function criar(request: APIRequestContext, endereco: string, data: unknown) {
  const resposta = await request.post(endereco, { data });
  expect(resposta.status(), await resposta.text()).toBe(201);
  return (await resposta.json()) as Record<string, string>;
}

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
  await page.locator('p-multiselect').click();
  await page.getByRole('option', { name: 'Processada', exact: true }).click();
  await page.keyboard.press('Escape');
  await page.getByLabel('Texto na linha').fill('at a.B');
  await page.getByRole('button', { name: 'Mostrar' }).click();
  await expect(linhas(page)).toHaveCount(1);
  await page.reload();
  await expect(linhas(page)).toHaveCount(1);
  await expect(page.getByLabel('Data inicial')).toHaveValue(/^2026-09-09T10:00/);
  await expect(page.getByLabel('Texto na linha')).toHaveValue('at a.B');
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
