import { expect, Page, test } from '@playwright/test';

// Começa com "Z" para o conjunto de exemplo continuar sendo o primeiro da lista nos outros testes.
const CONJUNTO = 'Zona de testes';

async function escolher(page: Page, campo: string, opcao: string) {
  await page.getByRole('dialog').getByRole('combobox', { name: campo }).click();
  await page.getByRole('option', { name: opcao, exact: true }).click();
}

async function cadastrarLog(page: Page, nome: string) {
  await page.getByRole('button', { name: 'Novo log' }).click();
  const janela = page.getByRole('dialog');
  await janela.getByLabel('Nome do log').fill(nome);
  await janela.getByLabel('Máquina', { exact: true }).fill('orangepi');
  await escolher(page, 'Tipo de log', 'Placas');
  await janela.getByRole('button', { name: 'Salvar' }).click();
}

/** Da janela que mostra a chave. */
async function fecharChave(page: Page): Promise<string> {
  const janela = page.getByRole('dialog', { name: /Chave de envio/ });
  const conteudo = (await janela.getByRole('group', { name: /^Arquivo/ }).textContent()) ?? '';
  const chave = /^chave=([\w-]{43})$/m.exec(conteudo)?.[1];
  expect(chave, conteudo).toBeTruthy();
  await page.keyboard.press('Escape');
  await expect(janela).toBeVisible();
  await janela.getByRole('button', { name: 'Já copiei a chave' }).click();
  await expect(janela).toBeHidden();
  return chave ?? '';
}

test('cria um conjunto, um tipo que o usa e dois logs de máquinas com o mesmo nome', async ({
  page,
  request,
}) => {
  await page.goto('/regras');
  await page.getByRole('button', { name: 'Novo conjunto' }).click();
  await page.getByRole('dialog').getByLabel('Nome').fill(CONJUNTO);
  await page.getByRole('dialog').getByRole('button', { name: 'Criar' }).click();
  await expect(page.getByText(`Conjunto ${CONJUNTO} criado.`)).toBeVisible();
  await expect(page.getByRole('combobox', { name: 'Conjunto de regras' })).toHaveText(CONJUNTO);
  await expect(page.getByText('Escolha ou crie um item na lista.')).toBeVisible();

  await page.getByRole('menuitem', { name: 'Configurações', exact: true }).click();
  await page.getByRole('menuitem', { name: 'Tipos de log' }).click();
  await page.getByRole('button', { name: 'Novo tipo' }).click();
  await page.getByRole('dialog').getByLabel('Nome').fill('Placas');
  await escolher(page, 'Conjunto de regras', CONJUNTO);
  await page.getByRole('dialog').getByRole('button', { name: 'Salvar' }).click();
  await expect(page.getByRole('row', { name: /Placas/ })).toContainText(CONJUNTO);

  await page.getByRole('menuitem', { name: 'Configurações', exact: true }).click();
  await page.getByRole('menuitem', { name: 'Cadastro de logs' }).click();
  await cadastrarLog(page, 'syslog_atanasio');
  await page.getByLabel('Endereço deste servidor').fill('http://10.8.0.1:8080');
  await expect(page.getByRole('group', { name: /^Arquivo/ })).toContainText(
    'servidor=http://10.8.0.1:8080',
  );
  const chaves = [await fecharChave(page)];
  await cadastrarLog(page, 'syslog_patioestacao');
  chaves.push(await fecharChave(page));
  await expect(page.getByRole('row', { name: /orangepi/ })).toHaveCount(2);

  // O mesmo nome na mesma máquina é recusado no campo, sem perder o que foi digitado.
  await cadastrarLog(page, 'syslog_atanasio');
  await expect(page.locator('#ajuda-nome')).toContainText('já tem um log com o nome');
  await expect(page.getByLabel('Nome do log')).toHaveValue('syslog_atanasio');
  await page.keyboard.press('Escape');

  await page.getByRole('button', { name: /Trocar a chave do log syslog_atanasio/ }).click();
  await page.getByRole('button', { name: 'Trocar', exact: true }).click();
  chaves.push(await fecharChave(page));
  expect(new Set(chaves).size).toBe(3);

  await page.reload();
  await expect(page.getByRole('row', { name: /syslog_atanasio/ })).toBeVisible();
  const consulta = await (await request.get('/api/logs')).text();
  for (const chave of chaves) {
    expect(await page.content()).not.toContain(chave);
    expect(consulta).not.toContain(chave);
  }

  await page.getByRole('menuitem', { name: 'Configurações', exact: true }).click();
  await page.getByRole('menuitem', { name: 'Tipos de log' }).click();
  await page.getByRole('button', { name: 'Excluir o tipo Placas' }).click();
  await page.getByRole('button', { name: 'Excluir', exact: true }).click();
  await expect(page.getByText(/2 logs usam este tipo: syslog_atanasio \(orangepi\)/)).toBeVisible();
});
