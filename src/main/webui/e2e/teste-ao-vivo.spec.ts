import { expect, Page, test } from '@playwright/test';

import { analisar, LOG_DE_EXEMPLO } from './apoio';
import { abrir, arrastar, blocos, campo, escolherNaLista, escrever, problemas } from './editor';

const painel = (page: Page) => page.getByRole('region', { name: 'Teste ao vivo' });
const linhas = (page: Page) => page.getByRole('textbox', { name: 'Linhas de log para testar' });
const eventos = (page: Page) =>
  page.getByRole('list', { name: 'Resultado do teste' }).getByRole('listitem');

async function posicao(page: Page, texto: string) {
  const caixa = await blocos(page).getByText(texto, { exact: true }).last().boundingBox();
  if (!caixa) {
    throw new Error(`Falta "${texto}" nos blocos`);
  }
  return caixa;
}

test('criar a regra do dhcp4, salvar e reprocessar baixa os não reconhecidos de 2 para 1', async ({
  page,
}) => {
  await analisar(page, LOG_DE_EXEMPLO);
  const analise = page.url();
  await abrir(page);
  await page.getByRole('button', { name: 'Trazer de uma análise' }).click();
  await page.getByRole('button', { name: 'Trazer linhas' }).click();
  await expect(linhas(page)).toHaveValue(/dhcp4 \(eth0\): request timed out\n.*Failed password/);
  await expect(eventos(page)).toHaveCount(2);

  await page.getByRole('button', { name: 'Nova regra' }).click();
  await escrever(page, 'Editar nome: Nova regra', 'DHCP sem resposta');
  await escrever(page, 'Editar id: nova_regra', 'dhcp_sem_resposta');
  const padrao = await posicao(page, 'padrão');
  await arrastar(page, 'texto', padrao.x + 85, padrao.y + 6);
  await escrever(page, 'Editar texto fixo: vazio', 'dhcp4 (');
  let anterior = await posicao(page, 'texto');
  await arrastar(page, 'variável', anterior.x + 3, anterior.y + 30);
  await escrever(page, 'Editar nome da variável: vazio', 'interface');
  await escolherNaLista(page, 'formato: inteiro', 'palavra');
  anterior = await posicao(page, 'variável');
  await arrastar(page, 'texto', anterior.x + 3, anterior.y + 30);
  await escrever(page, 'Editar texto fixo: vazio', '): request timed out');
  await expect(problemas(page)).toHaveCount(0);

  await expect(painel(page)).toContainText('Esta regra reconheceu 1 de 2 eventos.');
  await expect(eventos(page).first()).toContainText('Reconhecida por esta regra');
  await expect(eventos(page).first().locator('.texto mark')).toHaveText('eth0');

  await page.getByRole('button', { name: 'Salvar' }).click();
  await expect(page.getByText(/^Versão \d+ salva\.$/)).toBeVisible();

  await page.goto(analise);
  await page.getByRole('button', { name: 'Reprocessar' }).click();
  await page.getByRole('button', { name: 'Reprocessar agora' }).click();
  const comparacao = page.getByRole('region', { name: 'Comparação' });
  await expect(comparacao).toContainText('Não reconhecidos: de 2 para 1');
  await expect(comparacao).toContainText('dhcp# (eth#): request timed out');
  await page.getByRole('tab', { name: 'Não reconhecidos' }).click();
  await page.reload();
  await expect(comparacao).toContainText('de 2 para 1');
});

test('a página não rola além dos painéis', async ({ page }) => {
  await abrir(page);
  for (const aba of ['Regras', 'Heartbeats']) {
    await abrir(page, aba);
    expect(
      await page.evaluate(() => document.documentElement.scrollHeight - window.innerHeight),
    ).toBeLessThanOrEqual(0);
  }
});

test('o destaque fica no lugar certo com acento e com cores ANSI', async ({ page }) => {
  await abrir(page, 'Regras', /Leitura de GPIO/);
  const corpo = 'INFO  [br.Gpio] (ação 🚀) lendo 48 para pino 13';
  await linhas(page).fill(
    [
      `Sep  7 21:40:01 máquina standalone.sh[1]: \u001B[0m\u001B[32m21:40:01,123 ${corpo}\u001B[m`,
      `Sep  7 21:40:12 máquina standalone.sh[1]: #033[0m#033[32m21:40:12,123 ${corpo}#033[m`,
    ].join('\n'),
  );
  await expect(eventos(page)).toHaveCount(2);
  for (const evento of await eventos(page).all()) {
    await expect(evento.locator('.texto mark')).toHaveText(['48', '13']);
    await expect(evento.locator('.texto mark').first()).toHaveAttribute('title', 'valor');
    await expect(evento.locator('.texto')).toContainText(corpo.replace('  ', ' '));
    await expect(evento.locator('.texto')).not.toContainText('033');
  }
});

test('uma resposta atrasada nunca aparece depois de digitar', async ({ page }) => {
  await abrir(page, 'Regras', /Leitura de GPIO/);
  let pedidos = 0;
  await page.route('**/api/regras/testar', async (rota) => {
    if (++pedidos === 1) {
      await new Promise((r) => setTimeout(r, 1500));
    }
    // O navegador pode já ter cancelado o pedido.
    await rota.continue().catch(() => undefined);
  });
  await linhas(page).fill('Sep  7 21:40:01 h antigo: a');
  await expect.poll(() => pedidos).toBe(1);
  await linhas(page).fill('');
  await linhas(page).pressSequentially('Sep  7 21:40:01 h novo: b', { delay: 20 });
  await expect(eventos(page)).toContainText(['novo: b']);
  expect(pedidos).toBe(2);
  await page.waitForTimeout(1500);
  await expect(eventos(page)).toHaveCount(1);
  await expect(eventos(page)).toContainText(['novo: b']);

  // Ao mudar a regra, o resultado anterior some na hora.
  await escolherNaLista(page, 'prioridade: alta', 'baixa');
  await expect(painel(page)).toContainText('Testando…', { timeout: 350 });
  await expect(eventos(page)).toHaveCount(1);
});

test('a sugestão de intervalo entra no bloco do heartbeat e pode ser desfeita', async ({
  page,
}) => {
  await analisar(page, LOG_DE_EXEMPLO);
  await abrir(page, 'Heartbeats', /Leitura do GPIO/);
  const medida = page.getByRole('region', { name: 'Medir o intervalo' });
  await expect(medida).toContainText('Sugestão: a cada 11 s, com tolerância de 5,5 s');
  await medida.getByRole('button', { name: 'Usar a sugestão' }).click();
  await expect(campo(page, 'Editar tolerância, em segundos: 5.5')).toBeVisible();
  await expect(page.getByText('Mudanças não salvas')).toBeVisible();
  await campo(page, 'Editar tolerância, em segundos: 5.5').click();
  await page.keyboard.press('Escape');
  await page.keyboard.press('Control+z');
  await expect(page.getByText('Mudanças não salvas')).toHaveCount(0);
});
