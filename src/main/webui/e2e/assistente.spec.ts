import { expect, Page, test } from '@playwright/test';

import { analisar, LOG_DE_EXEMPLO } from './apoio';
import { LmStudioFalso, MODELO } from './lm-studio-falso';

let falso: LmStudioFalso;

test.beforeEach(async ({ request }) => {
  falso = await LmStudioFalso.abrir();
  // Sem o modelo escolhido pelo teste anterior.
  const configuracao = { data: { endereco: falso.endereco } };
  expect((await request.put('/api/assistente/configuracao', configuracao)).ok()).toBe(true);
});
test.afterEach(async ({ request }) => {
  await falso.fechar();
  // O banco é o mesmo para todos os arquivos, e há teste que começa da lista vazia.
  for (const { id } of (await (await request.get('/api/analises')).json()) as { id: string }[]) {
    await request.delete(`/api/analises/${id}`);
  }
});

async function testarEndereco(page: Page, endereco: string) {
  await page.goto('/configuracoes');
  await page.getByLabel('Endereço do servidor').fill(endereco);
  await page.getByRole('button', { name: 'Salvar e testar conexão' }).click();
}

async function conectar(page: Page) {
  await testarEndereco(page, falso.endereco);
  await expect(page.getByText('Conectado: 1 modelo disponível.')).toBeVisible();
  await page.getByRole('combobox', { name: 'Modelo' }).click();
  await page.getByRole('option', { name: MODELO }).click();
  await expect(page.getByText(`Modelo ${MODELO} salvo.`)).toBeVisible();
}

const explicar = (page: Page) => page.getByRole('button', { name: 'Explicar' });

async function marcarSenhaErrada(page: Page) {
  await page.getByRole('tab', { name: 'Não reconhecidos' }).click();
  await page.getByRole('checkbox', { name: /Marcar sshd: Failed password/ }).check();
}

test('explica a mensagem marcada, e HTML na resposta aparece como texto', async ({ page }) => {
  await conectar(page);
  await analisar(page, LOG_DE_EXEMPLO);
  falso.resposta = 'Senha errada. <img src=x onerror="window.invadido = true"><script>1</script>';
  await marcarSenhaErrada(page);
  await explicar(page).click();

  const explicacao = page.getByRole('region', { name: 'Explicação do modelo' });
  await expect(explicacao).toContainText(falso.resposta);
  await expect(explicacao).toContainText('Pode conter erros');
  await expect(explicacao.locator('img, script')).toHaveCount(0);
  expect(await page.evaluate(() => 'invadido' in window)).toBe(false);
  expect(falso.pedidos).toHaveLength(1);
  expect(falso.pedidos[0]).toContain('sshd: Failed password for root');
  expect(falso.pedidos[0]).not.toContain('orangepipcplus');
});

test('explica um stack trace pela janela de detalhe', async ({ page }) => {
  await conectar(page);
  await analisar(page, LOG_DE_EXEMPLO);
  await page.getByRole('button', { name: /Exceção Java com stack trace/ }).click();
  await page.getByRole('button', { name: /^Ver 7 linhas/ }).click();
  const janela = page.getByRole('dialog', { name: 'Detalhe do evento' });
  await janela.getByRole('button', { name: 'Explicar' }).click();
  await expect(janela).toContainText('Resposta de teste');
  await expect(janela).toContainText('a partir de 7 linhas do log');
});

test('a demora não trava a tela, e cancelar encerra o pedido ao modelo', async ({ page }) => {
  await conectar(page);
  await analisar(page, LOG_DE_EXEMPLO);
  falso.resposta = undefined;
  await marcarSenhaErrada(page);
  await explicar(page).click();
  await expect(page.getByText('O modelo está escrevendo')).toBeVisible();
  await expect.poll(() => falso.pedidos.length).toBe(1);

  await page.getByRole('tab', { name: 'Eventos' }).click();
  await expect(page.locator('app-eventos').getByText('263 eventos', { exact: true })).toBeVisible();
  await page.getByRole('tab', { name: 'Não reconhecidos' }).click();
  expect(falso.desistencias).toBe(0);
  await page.getByRole('button', { name: 'Cancelar' }).click();
  await expect(page.getByText('O modelo está escrevendo')).toHaveCount(0);
  await expect(explicar(page)).toBeEnabled();
  await expect.poll(() => falso.desistencias).toBe(1);
});

test('com o LM Studio desligado, o resto funciona e a tela diz o que fazer', async ({ page }) => {
  await conectar(page);
  await falso.fechar();
  await testarEndereco(page, falso.endereco);
  await expect(
    page.getByText(/Sem conexão com o LM Studio.*inicie o servidor local/),
  ).toBeVisible();

  await analisar(page, LOG_DE_EXEMPLO);
  await marcarSenhaErrada(page);
  await expect(explicar(page)).toBeDisabled();
  await expect(page.getByText(/Sem conexão com o LM Studio/)).toBeVisible();
  await expect(page.getByRole('button', { name: 'Verificar de novo' })).toBeVisible();
});
