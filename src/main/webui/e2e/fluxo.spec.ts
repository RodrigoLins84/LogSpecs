import { expect, Locator, Page, test } from '@playwright/test';

import { analisar, log, LOG_DE_EXEMPLO, total } from './apoio';

test('do envio do log de exemplo ao resultado, e a exclusão', async ({ page }) => {
  await analisar(page, LOG_DE_EXEMPLO);

  const atencao = page.getByRole('region', { name: 'Exige atenção' });
  await expect(atencao).toContainText('1 evento crítico');
  await expect(atencao).toContainText('2 falhas de heartbeat');
  await expect(atencao).toContainText(
    'Leitura do GPIO (host: orangepipcplus, pino: 13): Parou e não voltou',
  );
  await expect(atencao).toContainText(
    'Verificação da interface (host: orangepipcplus, interface: tun0): Interrupção',
  );
  await expect(atencao).toContainText('1 rajada');
  await expect(atencao).toContainText('4 vezes');

  await page.getByRole('tab', { name: 'Heartbeats' }).click();
  await expect(page.getByRole('img', { name: /1 falha, na tabela abaixo/ })).toHaveCount(2);
  const falhas = page.getByRole('region', { name: 'Falhas' }).getByRole('row');
  await expect(falhas).toHaveCount(3);
  await expect(falhas.nth(1)).toContainText('07/09/2026 22:04:58');

  await page.getByRole('tab', { name: 'Resumo' }).click();
  await page.getByRole('button', { name: /Exceção Java com stack trace/ }).click();
  await expect(total(page, '1 evento com estes filtros')).toBeVisible();
  await page.getByRole('button', { name: /^Ver 7 linhas/ }).click();
  const janela = page.getByRole('dialog', { name: 'Detalhe do evento' });
  await expect(janela).toContainText('at br.appdemo.Coletor.gravar(Coletor.java:88)');
  await expect(janela).toContainText('Caused by: java.net.ConnectException');
  await page.keyboard.press('Escape');

  await page.getByRole('tab', { name: 'Não reconhecidos' }).click();
  await expect(page.getByText('Failed password for root from #.#.#.# port # ssh#')).toBeVisible();

  // Recarregar volta para a mesma aba.
  await page.reload();
  await expect(page.getByRole('tab', { name: 'Não reconhecidos' })).toHaveAttribute(
    'aria-selected',
    'true',
  );

  await page.getByRole('menuitem', { name: 'Análises', exact: true }).click();
  await page.getByRole('button', { name: 'Excluir a análise de syslog-orangepi.log' }).click();
  await page.getByRole('button', { name: 'Excluir', exact: true }).click();
  await expect(page.getByText('Análise de syslog-orangepi.log excluída.')).toBeVisible();
  await expect(page.getByText('Nenhuma análise ainda')).toBeVisible();
});

test('HTML no log aparece como texto e não roda', async ({ page }) => {
  // Sem números: eles viram # em "Não reconhecidos".
  const ataque =
    '<script>window.invadido = true</script><img src=x onerror="window.invadido = true">';
  await analisar(
    page,
    log([
      `Sep  7 21:40:01 h p: ${ataque}`,
      `Sep  7 21:40:02 <b>h</b> kernel: [1.1] Unable to handle kernel ${ataque}`,
      'Sep  7 21:40:02 <b>h</b> kernel: [1.1] ---[ end trace 1 ]---',
    ]),
  );
  await expect(page.getByRole('region', { name: 'Exige atenção' })).toContainText(ataque);

  await page.getByRole('tab', { name: 'Não reconhecidos' }).click();
  await expect(page.getByRole('cell', { name: ataque, exact: true })).toBeVisible();
  await page.getByRole('tab', { name: 'Eventos' }).click();
  await expect(page.getByRole('cell', { name: ataque }).first()).toBeVisible();
  await page.getByRole('button', { name: /^Ver 2 linhas/ }).click();
  await expect(page.getByRole('dialog')).toContainText(ataque);

  expect(await page.locator('main img, main b, [role=dialog] img, main script').count()).toBe(0);
  expect(await page.evaluate(() => 'invadido' in window)).toBe(false);
});

/** Só Tab: o teste falha se o elemento não for alcançável. */
async function irAte(page: Page, alvo: Locator, tecla = 'Tab'): Promise<void> {
  await expect(alvo).toBeVisible();
  for (let i = 0; i < 80; i++) {
    if (await alvo.evaluate((e) => e === document.activeElement)) {
      return;
    }
    await page.keyboard.press(tecla);
  }
  throw new Error(`O foco não chegou em ${alvo}`);
}

test('fluxo principal só com o teclado', async ({ page }) => {
  await page.goto('/analises');
  await irAte(page, page.getByRole('link', { name: 'Nova análise' }).last());
  await page.keyboard.press('Enter');
  await expect(page).toHaveURL(/\/analises\/nova$/);

  const escolher = page.getByRole('button', { name: 'Escolher arquivos' });
  await irAte(page, escolher);
  const seletor = page.waitForEvent('filechooser');
  await page.keyboard.press('Enter');
  const antigo = log(['Sep  7 21:00:00 h p: antigo'], 'syslog.1');
  await (await seletor).setFiles([antigo, log(['Sep  7 22:00:00 h p: novo'])]);

  // Troca a ordem e destroca. O foco acompanha o arquivo.
  const nomes = page.locator('.arquivos .nome');
  await expect(nomes).toHaveCount(2);
  const primeiro = ((await nomes.first().textContent()) ?? '').replace('1. ', '').trim();
  await irAte(page, page.getByRole('button', { name: `Descer ${primeiro}` }));
  await page.keyboard.press('Enter');
  await expect(nomes.nth(1)).toHaveText(`2. ${primeiro}`);
  await expect(page.getByRole('button', { name: `Subir ${primeiro}` })).toBeFocused();
  await page.keyboard.press('Enter');
  await expect(nomes.first()).toHaveText(`1. ${primeiro}`);

  const data = page.getByRole('combobox', { name: 'Data de referência' });
  await irAte(page, data);
  await page.keyboard.press('ControlOrMeta+a');
  await page.keyboard.type('08/09/2026');

  await irAte(page, page.getByRole('combobox', { name: 'Versão das regras' }));
  await page.keyboard.press('ArrowDown');
  await page.keyboard.press('Enter');

  await irAte(page, page.getByRole('button', { name: 'Analisar' }));
  await page.keyboard.press('Enter');
  await expect(page.getByRole('heading', { name: 'Exige atenção' })).toBeVisible();
  await expect(page.getByText('syslog.1, syslog · 07/09/2026 21:00:00 a 22:00:00')).toBeVisible();

  await irAte(page, page.getByRole('tab', { name: 'Resumo' }));
  await page.keyboard.press('ArrowRight');
  await page.keyboard.press('Enter');
  await irAte(page, page.getByRole('textbox', { name: /Texto em qualquer linha/ }));
  await page.keyboard.type('antigo');
  await page.keyboard.press('Enter');
  await expect(total(page, '1 evento com estes filtros')).toBeVisible();

  const linhas = page.getByRole('button', { name: /^Ver 1 linha do evento/ });
  await irAte(page, linhas);
  await page.keyboard.press('Enter');
  await expect(page.getByRole('dialog', { name: 'Detalhe do evento' })).toContainText('antigo');
  await page.keyboard.press('Escape');
  await expect(page.getByRole('dialog')).toHaveCount(0);
  await expect(linhas).toBeFocused();
});

test('navega em 100 mil eventos sem travar', async ({ page }) => {
  const eventos = 100_000;
  const dois = (n: number) => String(n).padStart(2, '0');
  const linhas = Array.from({ length: eventos }, (_, i) => {
    const hora = `${dois(Math.floor(i / 3600) % 24)}:${dois(Math.floor(i / 60) % 60)}:${dois(i % 60)}`;
    return `Sep  ${1 + Math.floor(i / 86_400)} ${hora} h p${i % 7}: mensagem número ${i}`;
  });
  await analisar(page, log(linhas), 40_000);

  // Uma tarefa longa no navegador é o que o usuário sente como travamento.
  await page.evaluate(() => {
    const tarefas: number[] = [];
    Object.assign(window, { tarefas });
    new PerformanceObserver((lista) =>
      lista.getEntries().forEach((e) => tarefas.push(e.duration)),
    ).observe({ entryTypes: ['longtask'] });
  });
  await page.getByRole('tab', { name: 'Eventos' }).click();
  await expect(total(page, '100.000 eventos')).toBeVisible();

  const medir = async (acao: () => Promise<void>, esperado: string) => {
    const inicio = Date.now();
    await acao();
    await expect(page.getByRole('cell', { name: esperado, exact: true })).toBeVisible();
    expect(Date.now() - inicio, esperado).toBeLessThan(2_000);
  };
  const ir = (nome: string) => () => page.getByRole('button', { name: nome }).click();
  await medir(ir('Próxima página'), 'mensagem número 50');
  await medir(ir('Última página'), 'mensagem número 99999');
  await medir(ir('Página anterior'), 'mensagem número 99900');
  await medir(ir('Primeira página'), 'mensagem número 0');
  await medir(async () => {
    await page.getByRole('textbox', { name: /Texto em qualquer linha/ }).fill('número 77777');
    await page.keyboard.press('Enter');
  }, 'mensagem número 77777');

  // Só a página atual existe na tela.
  expect(await page.locator('app-eventos tbody tr').count()).toBeLessThanOrEqual(200);
  const maior = await page.evaluate(() =>
    Math.max(0, ...(window as unknown as { tarefas: number[] }).tarefas),
  );
  expect(maior).toBeLessThan(500);
});
