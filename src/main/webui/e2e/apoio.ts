import { APIRequestContext, expect, Page } from '@playwright/test';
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

/** Cria um log com as regras de exemplo e envia as linhas como o enviador faria. */
export async function receber(request: APIRequestContext, nome: string, linhas: string[]) {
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
