import { defineConfig, devices } from '@playwright/test';

const porta = process.env['E2E_PORTA'] ?? '8090';

/** Testes no navegador, com o aplicativo empacotado e um banco novo. Antes: ./mvnw package -DskipTests */
export default defineConfig({
  testDir: 'e2e',
  outputDir: '../../../target/e2e/resultados',
  // Uma análise por vez no servidor: em paralelo, um teste esperaria pelo log grande do outro.
  workers: 1,
  timeout: 60_000,
  expect: { timeout: 10_000 },
  forbidOnly: !!process.env['CI'],
  reporter: 'list',
  use: {
    ...devices['Desktop Chrome'],
    viewport: { width: 1280, height: 800 },
    locale: 'pt-BR',
    // Um fuso com horário de verão no passado: o horário do log não pode mudar com ele.
    timezoneId: 'America/Sao_Paulo',
    baseURL: `http://127.0.0.1:${porta}`,
    trace: 'retain-on-failure',
  },
  webServer: {
    command: 'e2e/servidor.sh',
    url: `http://127.0.0.1:${porta}/q/health/ready`,
    timeout: 60_000,
    // Nunca aproveita um servidor aberto: poderia ser o do usuário, com os dados dele.
    reuseExistingServer: false,
    gracefulShutdown: { signal: 'SIGTERM', timeout: 15_000 },
  },
});
