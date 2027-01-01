import { APIRequestContext, expect, test } from '@playwright/test';

import { abrir, arrastar, blocos, campo, escolherNaLista, escrever, problemas } from './editor';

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

test('a lista de regras e o teste ao vivo rolam quando não cabem', async ({ page }) => {
  await page.setViewportSize({ width: 1280, height: 500 });
  await abrir(page, 'Regras');
  const ultima = page.locator('.lista').getByRole('option').last();
  await expect(ultima).not.toBeInViewport();
  await page.locator('.lista').hover();
  await page.mouse.wheel(0, 10_000);
  await expect(ultima).toBeInViewport();

  // Sem cabeçalho de syslog, as linhas viram um evento só, mais alto que o painel.
  const teste = page.getByRole('region', { name: 'Teste ao vivo' });
  await teste.getByRole('textbox').fill(Array(40).fill('linha qualquer').join('\n'));
  const fim = teste.locator('.linha').last();
  await expect(fim).toContainText('40');
  await expect(fim).not.toBeInViewport();
  await teste.getByRole('list').hover();
  await page.mouse.wheel(0, 10_000);
  await expect(fim).toBeInViewport();
});
