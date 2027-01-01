import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';

import { Analise, EventoResumido, Pagina, RelatorioCompacto } from '../../api/models';
import { Assistente } from '../../compartilhado/assistente';
import { Resultado } from './resultado';

const ATAQUE = '<script>alert(1)</script><img src=x onerror=alert(1)>';

const ANALISE: Analise = {
  id: 'a1',
  situacao: 'CONCLUIDA',
  dataReferencia: '2026-09-08',
  regras: { id: 'v1', conjuntoId: 'c1', conjunto: 'Orange Pi', numero: 3 },
  arquivos: [{ ordem: 0, nome: 'syslog', sha256: '', tamanho: 10 }],
  inicioLog: '2026-09-07T21:40:01',
  fimLog: '2026-09-07T22:09:59',
  criadaEm: '2026-09-08T12:00:00Z',
};

const EVENTO: EventoResumido = {
  id: 7,
  arquivo: 0,
  linha: 106,
  quantidadeLinhas: 2,
  ocorridoEm: '2026-09-07T21:50:02',
  host: 'h',
  processo: 'java',
  regra: 'excecao_java',
  categoria: 'APLICACAO',
  severidade: 'CRITICO',
  repeticoes: 1,
  campos: { detalhe: ATAQUE },
  mensagem: ATAQUE,
};

const RELATORIO: RelatorioCompacto = {
  totais: {
    linhas: 275,
    eventos: 263,
    reconhecidos: 261,
    naoReconhecidos: 2,
    linhasSemCabecalho: 0,
  },
  porRegra: { gpio: 134, excecao_java: 1 },
  porSeveridade: { CRITICO: 1, ERRO: 0, AVISO: 0, INFO: 262 },
  distribuicoes: { gpio: { valor: { '48': 19, '49': 115 } } },
  grupos: [],
  falhasHeartbeat: [
    {
      heartbeat: 'hb',
      tipo: 'nao_voltou',
      chave: { pino: '13' },
      de: '2026-09-07T22:04:58',
      ate: '2026-09-07T22:09:59',
      segundos: 301,
      ocorrenciasPerdidas: 26,
      logSemLinhas: true,
    },
  ],
  rajadas: [],
  naoReconhecidos: [],
  cortados: { falhasHeartbeat: 4 },
};

const pagina = (itens: EventoResumido[], total = itens.length): Pagina => ({
  itens,
  total,
  pagina: 0,
  tamanho: 50,
});

describe('Resultado', () => {
  let http: HttpTestingController;
  let navegacao: RouterTestingHarness;
  const raiz = () => navegacao.routeNativeElement as HTMLElement;
  const texto = () => raiz().textContent ?? '';

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter(
          [{ path: 'analises/:id', component: Resultado }],
          withComponentInputBinding(),
        ),
        provideHttpClient(),
        provideHttpClientTesting(),
        // A verificação da conexão é testada em explicacao.spec.ts.
        {
          provide: Assistente,
          useValue: {
            motivo: signal(undefined),
            verificando: signal(false),
            verificar: () => undefined,
          },
        },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    // O andamento do relatório do modelo é testado em relatorio-do-modelo.spec.ts.
    http.match('/api/analises/a1/relatorio-descritivo');
    http.match('/api/analises/a2/relatorio-descritivo');
    http.verify();
  });

  async function atualizar(): Promise<void> {
    await new Promise((r) => setTimeout(r));
    navegacao.detectChanges();
  }

  async function abrir(endereco: string, analise = ANALISE): Promise<void> {
    navegacao = await RouterTestingHarness.create(endereco);
    http.expectOne('/api/analises/a1').flush(analise);
    await atualizar();
  }

  async function responder(endereco: string, corpo: object): Promise<void> {
    http.expectOne((p) => p.urlWithParams === endereco).flush(corpo);
    await atualizar();
  }

  async function responderRelatorioERegras(relatorio = RELATORIO): Promise<void> {
    await responder('/api/analises/a1/relatorio', relatorio);
    await responder('/api/conjuntos/c1/versoes/3', {
      regras: {
        regras: [{ id: 'gpio', nome: 'Leitura de GPIO', categoria: 'METRICA' }],
        heartbeats: [{ id: 'hb', nome: 'Leitura do pino' }],
      },
    });
  }

  it('mostra primeiro o que exige atenção, com os nomes das regras', async () => {
    await abrir('/analises/a1');
    await responderRelatorioERegras();
    await responder(
      '/api/analises/a1/eventos?severidade=CRITICO&tamanho=5',
      pagina([{ ...EVENTO, mensagem: 'pane' }]),
    );
    const atencao = raiz().querySelector('[aria-labelledby=titulo-atencao]')?.textContent ?? '';
    expect(atencao).toContain('java: pane');
    // Uma na lista e quatro cortadas dela.
    expect(atencao).toContain('5 falhas de heartbeat');
    expect(atencao).toContain('Leitura do pino (pino: 13): Parou e não voltou');
    expect(atencao).toContain('O log inteiro parou');
    expect(texto()).toContain('Ficaram de fora: 4 em falhas de heartbeat');
    const distribuicao = [...raiz().querySelectorAll('.colunas > div:nth-child(2) td')];
    expect(distribuicao.map((c) => c.textContent?.trim())).toEqual(['49', '115', '48', '19']);
  });

  it('diz quando nada exige atenção e não consulta os críticos', async () => {
    await abrir('/analises/a1');
    await responderRelatorioERegras({
      ...RELATORIO,
      porSeveridade: { INFO: 1 },
      falhasHeartbeat: [],
      cortados: undefined,
    });
    expect(texto()).toContain('Nenhum evento crítico, falha de heartbeat ou rajada');
  });

  it('mostra HTML do log como texto, na lista e no detalhe', async () => {
    await abrir('/analises/a1?aba=eventos');
    await responderRelatorioERegras();
    await responder('/api/analises/a1/eventos?pagina=0&tamanho=50', pagina([EVENTO]));
    expect(raiz().querySelector('td.log')?.textContent).toContain(ATAQUE);

    raiz().querySelector<HTMLElement>('[aria-label^="Ver 2 linhas"]')?.click();
    await atualizar();
    await responder('/api/analises/a1/eventos/7', {
      evento: EVENTO,
      linhas: [
        { numero: 106, texto: ATAQUE },
        { numero: 108, texto: '\tat a.B' },
      ],
    });
    const janela = document.querySelector('[role=dialog]');
    expect(janela?.querySelector('.texto')?.textContent).toBe(ATAQUE);
    expect(janela?.textContent).toContain('108');
    expect(
      document.querySelector('td script, td img, [role=dialog] script, [role=dialog] img'),
    ).toBe(null);
  });

  it('filtra e volta para a primeira página', async () => {
    await abrir('/analises/a1?aba=eventos');
    await responderRelatorioERegras();
    await responder('/api/analises/a1/eventos?pagina=0&tamanho=50', pagina([EVENTO], 120));
    raiz().querySelector<HTMLElement>('[aria-label="Próxima página"], .p-paginator-next')?.click();
    await atualizar();
    // A página anterior continua na tela enquanto a nova não chega.
    expect(raiz().querySelectorAll('td.log')).toHaveLength(1);
    await responder('/api/analises/a1/eventos?pagina=1&tamanho=50', pagina([EVENTO], 120));

    const campo = raiz().querySelector<HTMLInputElement>('#filtro-texto');
    if (campo) {
      campo.value = 'a+b&c';
      campo.dispatchEvent(new Event('input'));
    }
    raiz().querySelector('form')?.dispatchEvent(new Event('submit'));
    await atualizar();
    await responder('/api/analises/a1/eventos?pagina=0&tamanho=50&texto=a%2Bb%26c', pagina([]));
    expect(texto()).toContain('0 eventos com estes filtros');
    expect(texto()).toContain('Mude ou limpe os filtros');
  });

  it('mostra o erro de uma aba e tenta de novo', async () => {
    await abrir('/analises/a1?aba=nao-reconhecidos');
    await responderRelatorioERegras();
    http
      .expectOne((p) => p.url === '/api/analises/a1/nao-reconhecidos')
      .flush({ detail: 'Banco fora do ar' }, { status: 500, statusText: 'x' });
    await atualizar();
    expect(texto()).toContain('Banco fora do ar');
    raiz().querySelector<HTMLElement>('app-erro button')?.click();
    await atualizar();
    await responder('/api/analises/a1/nao-reconhecidos?pagina=0&tamanho=50', pagina([]));
    expect(texto()).toContain('As regras reconheceram todos os eventos');
  });

  it('explica um exemplo de cada mensagem marcada', async () => {
    await abrir('/analises/a1?aba=nao-reconhecidos');
    await responderRelatorioERegras();
    const mensagem = (exemploId: number, texto: string) => ({
      processo: 'p',
      mensagem: texto,
      eventos: 1,
      ocorrencias: 1,
      severidade: 'INFO',
      primeira: EVENTO.ocorridoEm,
      ultima: EVENTO.ocorridoEm,
      exemploId,
    });
    await responder('/api/analises/a1/nao-reconhecidos?pagina=0&tamanho=50', {
      itens: [mensagem(7, 'a'), mensagem(8, 'b'), mensagem(9, 'c')],
      total: 3,
      pagina: 0,
      tamanho: 50,
    });
    for (const nome of ['Marcar p: a', 'Marcar p: c']) {
      raiz().querySelector<HTMLElement>(`input[aria-label="${nome}"]`)?.click();
      await atualizar();
    }
    expect(texto()).toContain('2 mensagens marcadas');
    raiz().querySelector<HTMLElement>('app-explicacao button')?.click();
    await atualizar();
    const pedido = http.expectOne('/api/assistente/explicar');
    expect(pedido.request.body).toEqual({ analiseId: 'a1', eventos: [7, 9] });
  });

  it('desenha os heartbeats e repete cada falha na tabela', async () => {
    await abrir('/analises/a1?aba=heartbeats');
    await responderRelatorioERegras();
    await responder('/api/analises/a1/heartbeats', {
      inicioLog: ANALISE.inicioLog,
      fimLog: ANALISE.fimLog,
      falhasCortadas: 4,
      heartbeats: [
        {
          id: 'hb',
          nome: 'Leitura do pino',
          regra: 'gpio',
          severidade: 'ERRO',
          intervaloSegundos: 11,
          toleranciaSegundos: 5,
          series: [
            {
              chave: { pino: '13' },
              ocorrencias: 134,
              primeira: ANALISE.inicioLog,
              ultima: '2026-09-07T22:04:58',
            },
          ],
          falhas: RELATORIO.falhasHeartbeat,
        },
      ],
    });
    const desenho = raiz().querySelector('svg[role=img]');
    expect(desenho?.getAttribute('aria-label')).toBe(
      'Linha do tempo de pino: 13: 134 ocorrências, 1 falha, na tabela abaixo',
    );
    expect(desenho?.querySelectorAll('.sem-linhas')).toHaveLength(1);
    expect(desenho?.querySelector('title')?.textContent).toContain('Parou e não voltou');
    const linha = raiz().querySelector('app-heartbeats tbody tr')?.textContent;
    expect(linha).toContain('5 min 1 s');
    expect(linha).toContain('O log inteiro parou');
    expect(texto()).toContain('Outras 4');
  });

  it('continua sem os nomes das regras, mas avisa', async () => {
    await abrir('/analises/a1');
    await responder('/api/analises/a1/relatorio', { ...RELATORIO, porSeveridade: {} });
    http.expectOne('/api/conjuntos/c1/versoes/3').flush(null, { status: 500, statusText: 'x' });
    await atualizar();
    expect(texto()).toContain('mostra os códigos delas');
    expect(texto()).toContain('excecao_java');
  });

  it.each([
    [[], undefined, 'não têm heartbeats'],
    [[{ id: 'hb', nome: 'x', series: [], falhas: [] }], undefined, 'não tem horários'],
    [[{ id: 'hb', nome: 'x', series: [], falhas: [] }], ANALISE.inicioLog, 'Nenhuma falha'],
  ])('explica a aba de heartbeats vazia (%#)', async (heartbeats, horario, explicacao) => {
    await abrir('/analises/a1?aba=heartbeats');
    await responderRelatorioERegras();
    expect(texto()).toContain('Carregando');
    await responder('/api/analises/a1/heartbeats', {
      inicioLog: horario,
      fimLog: horario,
      falhasCortadas: 0,
      heartbeats,
    });
    expect(texto()).toContain(explicacao);
  });

  it('explica a análise que não existe', async () => {
    navegacao = await RouterTestingHarness.create('/analises/a1');
    expect(texto()).toContain('Carregando');
    http
      .expectOne('/api/analises/a1')
      .flush({ detail: 'Análise não encontrada' }, { status: 404, statusText: 'x' });
    await atualizar();
    expect(texto()).toContain('Análise não encontrada');
  });

  it('mostra o motivo da falha, sem abas nem consultas de resultado', async () => {
    await abrir('/analises/a1', { ...ANALISE, situacao: 'FALHOU', erro: 'Disco cheio' });
    expect(texto()).toContain('A análise falhou: Disco cheio');
    expect(raiz().querySelector('p-tabs')).toBeNull();
  });

  it('avisa que a análise está na fila', async () => {
    await abrir('/analises/a1', { ...ANALISE, situacao: 'NA_FILA' });
    expect(texto()).toContain('Na fila');
    await TestBed.inject(Router).navigateByUrl('/analises/a1?aba=eventos');
    http.expectNone((p) => p.url.includes('eventos'));
  });

  it('reprocessa com a versão mais nova e compara com a análise anterior', async () => {
    await abrir('/analises/a1?aba=nao-reconhecidos');
    await responderRelatorioERegras();
    const vazia = { itens: [], total: 0, pagina: 0, tamanho: 50 };
    await responder('/api/analises/a1/nao-reconhecidos?pagina=0&tamanho=50', vazia);
    const clicar = async (nome: string) => {
      [...document.querySelectorAll('button')]
        .find((b) => (b.getAttribute('aria-label') ?? b.textContent?.trim()) === nome)
        ?.click();
      await atualizar();
    };
    await clicar('Reprocessar');
    await responder('/api/conjuntos/c1/versoes', [
      { id: 'v2', numero: 4, criadoEm: '2026-09-08T13:00:00Z' },
      { id: 'v1', numero: 3, criadoEm: '2026-09-08T12:00:00Z' },
    ]);
    await clicar('Reprocessar agora');
    const pedido = http.expectOne('/api/analises/a1/reprocessar');
    expect(pedido.request.body).toEqual({ versaoRegrasId: 'v2' });
    pedido.flush({ ...ANALISE, id: 'a2', situacao: 'NA_FILA' });
    await atualizar();
    expect(TestBed.inject(Router).url).toBe('/analises/a2?comparar=a1');

    await responder('/api/analises/a2', { ...ANALISE, id: 'a2' });
    await responder('/api/analises/a2/relatorio', { ...RELATORIO, porSeveridade: { INFO: 1 } });
    await responder('/api/conjuntos/c1/versoes/3', { regras: { regras: [] } });
    await responder('/api/analises/a2/comparacao?com=a1', {
      antes: 2,
      depois: 1,
      sairam: [{ processo: 'NetworkManager', mensagem: ATAQUE, eventos: 1, exemploId: 7 }],
      totalSairam: 1,
      entraram: [],
      totalEntraram: 0,
    });
    const comparacao = raiz().querySelector('app-comparacao');
    expect(comparacao?.textContent).toContain('Não reconhecidos: de 2 para 1');
    expect(comparacao?.textContent).toContain(ATAQUE);
    expect(comparacao?.querySelector('img')).toBeNull();

    // Trocar de aba não perde a comparação; fechar tira do endereço.
    const roteador = TestBed.inject(Router);
    await clicar('Fechar a comparação');
    expect(roteador.url).toBe('/analises/a2');
    expect(raiz().querySelector('app-comparacao')).toBeNull();
  });
});
