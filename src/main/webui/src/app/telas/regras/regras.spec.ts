import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component, input, output } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { provideRouter } from '@angular/router';
import { providePrimeNG } from 'primeng/config';

import { Andamento, RegraSugerida } from '../../api/models';
import { ProblemaDoItem } from './blocos/problemas';
import { Alteracao, ItemEditado } from './edicao';
import { EditorBlocos } from './editor-blocos';
import { ConjuntoRegras, Regra } from './modelo';
import { Regras } from './regras';

/** O jsdom não mede SVG, e o Blockly precisa disso. O editor de verdade é testado no navegador, em e2e/regras.spec.ts. */
@Component({ selector: 'app-editor-blocos', template: `` })
class EditorFalso {
  readonly item = input.required<ItemEditado>();
  readonly conjunto = input.required<ConjuntoRegras>();
  readonly somenteLeitura = input(false);
  readonly problemas = input<readonly ProblemaDoItem[]>([]);
  readonly alterado = output<Alteracao>();
}

const regra = (id: string): Regra => ({
  id,
  nome: `Regra ${id}`,
  categoria: 'X',
  severidade: 'INFO',
  prioridade: 'normal',
  padrao: [{ tipo: 'espaco' }],
});
const REGRAS: ConjuntoRegras = { versao: '1.0', nome: 'pi', regras: [regra('a'), regra('b')] };
const resumo = (numero: number) => ({ id: `v${numero}`, numero, criadoEm: '2026-09-08T12:00:00Z' });

describe('Regras', () => {
  let tela: ComponentFixture<Regras>;
  let http: HttpTestingController;
  const raiz = () => tela.nativeElement as HTMLElement;
  const texto = () => (raiz().textContent ?? '').replace(/\s+/g, ' ');
  const editor = () =>
    tela.debugElement.query(By.directive(EditorFalso)).componentInstance as EditorFalso;
  const botao = (nome: string) =>
    [...document.querySelectorAll('button')].find(
      (b) => (b.getAttribute('aria-label') ?? b.textContent?.trim()) === nome,
    );

  async function atualizar(espera = 0): Promise<void> {
    await new Promise((r) => setTimeout(r, espera));
    tela.detectChanges();
    await new Promise((r) => setTimeout(r));
    tela.detectChanges();
  }

  async function clicar(nome: string): Promise<void> {
    const alvo = botao(nome);
    expect(alvo, nome).toBeTruthy();
    alvo?.click();
    await atualizar();
  }

  async function responder(url: string, corpo: object, metodo = 'GET'): Promise<void> {
    http.expectOne({ url, method: metodo }).flush(corpo);
    await atualizar();
  }

  async function validar(problemas: object[] = []): Promise<void> {
    await atualizar(450);
    await responder('/api/regras/validar', { valido: !problemas.length, problemas }, 'POST');
  }

  async function alterar(mudanca: Partial<Regra>, problemas: Alteracao['problemas'] = []) {
    const json = { ...(editor().item().json as Regra), ...mudanca };
    editor().alterado.emit({ json, problemas });
    await atualizar();
  }

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        providePrimeNG(),
      ],
    }).overrideComponent(Regras, {
      remove: { imports: [EditorBlocos] },
      add: { imports: [EditorFalso] },
    });
    http = TestBed.inject(HttpTestingController);
    tela = TestBed.createComponent(Regras);
    tela.detectChanges();
    await responder('/api/conjuntos', [
      { id: 'c', nome: 'pi', criadoEm: '', versaoAtual: resumo(1) },
    ]);
    await responder('/api/conjuntos/c/versoes', [resumo(2), resumo(1)]);
    await responder('/api/conjuntos/c/versoes/2', {
      ...resumo(2),
      conjuntoId: 'c',
      regras: REGRAS,
    });
    await validar();
  });

  afterEach(() => http.verify());

  it('abre a versão atual no primeiro item, sem nada a salvar', () => {
    expect(texto()).toContain('Versão 2');
    expect(editor().item().json).toEqual(REGRAS.regras[0]);
    expect(botao('Salvar')?.disabled).toBe(true);
    expect(tela.componentInstance.podeSair()).toBe(true);
  });

  it('salva só o que mudou, a partir da versão aberta', async () => {
    await alterar({ prioridade: 'alta' });
    await validar();
    await clicar('Salvar');
    const pedido = http.expectOne({ url: '/api/conjuntos/c/versoes', method: 'POST' });
    expect(pedido.request.body).toEqual({
      versaoBase: 2,
      regras: { ...REGRAS, regras: [{ ...regra('a'), prioridade: 'alta' }, regra('b')] },
      layout: {},
    });
    pedido.flush({ ...resumo(3), conjuntoId: 'c', regras: {} });
    await atualizar();
    expect(texto()).toContain('Versão 3 salva.');
    expect(botao('Salvar')?.disabled).toBe(true);
  });

  it('entrega os erros ao editor do item, marca a aba e não deixa salvar', async () => {
    await alterar({ id: 'b' });
    await validar([
      { caminho: 'regras[0].id', codigo: 'ID_REPETIDO', mensagem: 'Repetido', aviso: false },
    ]);
    expect(editor().problemas()).toEqual([{ caminho: 'id', mensagem: 'Repetido', aviso: false }]);
    expect(texto()).toContain('(1 com erro)');
    expect(texto()).toContain('1 problema impede salvar');
    expect(botao('Salvar')?.disabled).toBe(true);
    // O erro continua no item certo depois de mudar a ordem.
    await clicar('Descer na lista');
    expect(editor().problemas()).toHaveLength(1);
    await validar();
    expect(botao('Salvar')?.disabled).toBe(false);
  });

  it('não deixa salvar com um bloco solto', async () => {
    await alterar({}, [{ bloco: 'x', mensagem: 'solto' }]);
    expect(texto()).toContain('1 problema impede salvar');
    expect(botao('Salvar')?.disabled).toBe(true);
  });

  it('mantém a edição quando outra janela salvou antes', async () => {
    await alterar({ prioridade: 'alta' });
    await validar();
    await clicar('Salvar');
    http
      .expectOne({ url: '/api/conjuntos/c/versoes', method: 'POST' })
      .flush({ detail: 'As regras mudaram' }, { status: 409, statusText: 'Conflict' });
    await atualizar();
    expect(texto()).toContain('As regras mudaram');
    expect(editor().item().json).toMatchObject({ prioridade: 'alta' });
    expect(botao('Salvar')?.disabled).toBe(false);
  });

  it('abre uma versão antiga só para leitura, sem perder a edição, e a traz de volta', async () => {
    await alterar({ prioridade: 'alta' });
    await validar();
    const antigas = { ...REGRAS, regras: [regra('velha')] };
    const abrirAntiga = async () => {
      await clicar('Versão 2. Abrir o histórico');
      await responder('/api/conjuntos/c/versoes', [resumo(2), resumo(1)]);
      await clicar('Abrir a versão 1');
      await responder('/api/conjuntos/c/versoes/1', {
        ...resumo(1),
        conjuntoId: 'c',
        regras: antigas,
      });
    };
    await abrirAntiga();
    expect(texto()).toContain('Versão 1, de');
    expect(editor().somenteLeitura()).toBe(true);
    expect(botao('Salvar')).toBeUndefined();

    await clicar('Voltar à edição');
    expect(editor().somenteLeitura()).toBe(false);
    expect(editor().item().json).toMatchObject({ id: 'a', prioridade: 'alta' });

    await abrirAntiga();
    await clicar('Usar esta versão');
    await clicar('Descartar');
    await validar();
    await clicar('Salvar');
    const pedido = http.expectOne({ url: '/api/conjuntos/c/versoes', method: 'POST' });
    expect(pedido.request.body).toMatchObject({ versaoBase: 2, regras: antigas });
  });

  it('pede confirmação antes de sair com mudanças', async () => {
    await alterar({ prioridade: 'alta' });
    await validar();
    const saida = tela.componentInstance.podeSair();
    await atualizar();
    await clicar('Cancelar');
    expect(await saida).toBe(false);
  });

  it('deixa sair depois de confirmar', async () => {
    await alterar({ prioridade: 'alta' });
    await validar();
    const saida = tela.componentInstance.podeSair();
    await atualizar();
    [...document.querySelectorAll<HTMLElement>('[role=alertdialog] button')].at(-1)?.click();
    expect(await saida).toBe(true);
  });

  describe('novo conjunto', () => {
    async function preencher(nome: string, origem?: string): Promise<void> {
      await clicar('Novo conjunto');
      const campo = document.querySelector<HTMLInputElement>('#nome-do-conjunto');
      if (campo) {
        campo.value = nome;
        campo.dispatchEvent(new Event('input'));
      }
      await atualizar();
      if (origem) {
        document.querySelector<HTMLElement>('app-novo-conjunto p-select')?.click();
        await atualizar();
        [...document.querySelectorAll<HTMLElement>('[role=option]')]
          .find((o) => o.textContent?.trim() === origem)
          ?.click();
        await atualizar();
      }
      await clicar('Criar');
    }

    async function abrirCriado(regras: ConjuntoRegras): Promise<void> {
      await responder('/api/conjuntos/n/versoes', [{ ...resumo(1), id: 'n1' }]);
      await responder('/api/conjuntos/n/versoes/1', { ...resumo(1), conjuntoId: 'n', regras });
      await validar();
    }

    it('cria um vazio e já o abre', async () => {
      await preencher(' Placas ');
      const pedido = http.expectOne({ url: '/api/conjuntos', method: 'POST' });
      const regras = { versao: '1.0' as const, nome: 'Placas', regras: [] };
      expect(pedido.request.body).toEqual({ regras });
      pedido.flush({ ...resumo(1), id: 'n1', conjuntoId: 'n', regras });
      await atualizar();
      await abrirCriado(regras);
      expect(texto()).toContain('Conjunto Placas criado.');
      expect(texto()).toContain('Versão 1');
      expect(tela.debugElement.query(By.directive(EditorFalso))).toBeNull();
    });

    it('copia a última versão salva de outro, só com o nome trocado', async () => {
      await preencher('Cópia', 'Cópia de pi');
      await responder('/api/conjuntos/c/versoes', [resumo(4)]);
      const layout = { regras: { a: { x: 1, y: 2 } } };
      await responder('/api/conjuntos/c/versoes/4', {
        ...resumo(4),
        conjuntoId: 'c',
        regras: REGRAS,
        layout,
      });
      const pedido = http.expectOne({ url: '/api/conjuntos', method: 'POST' });
      const regras = { ...REGRAS, nome: 'Cópia' };
      expect(pedido.request.body).toEqual({
        regras,
        layout,
        comentario: 'Copiado de pi, versão 4',
      });
      pedido.flush({ ...resumo(1), id: 'n1', conjuntoId: 'n', regras });
      await atualizar();
      await abrirCriado(regras);
      expect(editor().conjunto().nome).toBe('Cópia');
    });

    it('mostra o nome repetido na própria janela', async () => {
      await preencher('pi');
      http
        .expectOne({ url: '/api/conjuntos', method: 'POST' })
        .flush({ detail: 'Já existe um conjunto' }, { status: 409, statusText: 'x' });
      await atualizar();
      expect(texto()).toContain('Versão 2');
      expect(document.querySelector('app-novo-conjunto, [role=dialog]')?.textContent).toContain(
        'Já existe um conjunto',
      );
    });

    it('espera salvar ou descartar as mudanças', async () => {
      await alterar({ prioridade: 'alta' });
      await validar();
      expect(botao('Novo conjunto')?.disabled).toBe(true);
    });
  });

  it('explica quando não consegue validar', async () => {
    await alterar({ prioridade: 'alta' });
    await atualizar(450);
    http.expectOne('/api/regras/validar').error(new ProgressEvent('error'));
    await atualizar();
    expect(texto()).toContain('Não foi possível validar as regras. O servidor não respondeu');
  });

  describe('com uma sugestão no endereço', () => {
    const ATAQUE = '<img src=x onerror=alert(1)>';
    const SUGESTAO: RegraSugerida = {
      conjuntoId: 'c',
      regra: { ...regra('b'), nome: 'Sugerida', quando: { agrupamento: 'g' } },
      agrupamento: { id: 'g', processos: ['p'], modo: 'continuacao', continuacao: [] },
      explicacao: ATAQUE,
      modelo: 'gemma',
      valida: true,
      erros: [],
      avisos: [],
      linhas: ['linha 1', 'linha 2'],
      outrasNaoReconhecidas: 3,
      outrasReconhecidas: 0,
    };

    async function receber(
      sugestao: RegraSugerida,
      origem: Partial<Andamento> = { analiseId: 'a' },
    ): Promise<void> {
      tela.componentRef.setInput('sugestao', 's1');
      await atualizar();
      await responder('/api/assistente/sugestoes/s1', {
        id: 's1',
        ...origem,
        situacao: 'PRONTA',
        tentativa: 1,
        tentativas: 3,
        sugestao,
      });
      await atualizar(450);
      http.match('/api/regras/validar').forEach((p) => p.flush({ valido: true, problemas: [] }));
      http.match('/api/regras/testar').forEach((p) => p.flush({ linhas: [], eventos: [] }));
      await atualizar();
    }

    it('abre a regra e o agrupamento, com as linhas no teste, e só grava ao salvar', async () => {
      await receber(SUGESTAO);
      // Já havia uma regra "b".
      expect(editor().item().json).toMatchObject({
        id: 'b_2',
        nome: 'Sugerida',
        quando: { agrupamento: 'g' },
      });
      expect(editor().conjunto().agrupamentos).toEqual([SUGESTAO.agrupamento]);
      expect(document.querySelector('textarea')?.value).toBe('linha 1\nlinha 2');
      expect(texto()).toContain('Regra sugerida, ainda não salva');
      expect(texto()).toContain(ATAQUE);
      expect(raiz().querySelector('img')).toBeNull();
      expect(texto()).toContain('3 outros não reconhecidos');
      http.expectNone({ url: '/api/conjuntos/c/versoes', method: 'POST' });
      await clicar('Salvar');
      const pedido = http.expectOne({ url: '/api/conjuntos/c/versoes', method: 'POST' });
      expect((pedido.request.body as { regras: ConjuntoRegras }).regras.regras).toHaveLength(3);
    });

    it('de um log contínuo, leva de volta ao período depois de salvar', async () => {
      await receber(SUGESTAO, {
        logId: 'l1',
        de: '2026-09-07T21:00:00',
        ate: '2026-09-07T22:00:00.999999',
      });
      expect(texto()).toContain('casa com eventos do período do log: 3 outros');
      const voltar = () =>
        [...raiz().querySelectorAll('a')].find((a) => a.textContent?.trim() === 'Voltar ao log');
      expect(voltar()).toBeUndefined();
      await clicar('Salvar');
      http
        .expectOne({ url: '/api/conjuntos/c/versoes', method: 'POST' })
        .flush({ id: 'v4', numero: 4 });
      await atualizar();
      expect(texto()).toContain('Versão 4 salva. A regra só vale para linhas novas');
      expect(decodeURIComponent(voltar()?.getAttribute('href') ?? '')).toBe(
        '/logs/l1?de=2026-09-07T21:00:00&ate=2026-09-07T22:00:00',
      );
    });

    it('mostra os erros da que não serviu', async () => {
      await receber({ ...SUGESTAO, valida: false, erros: ['A regra não casa com 1 de 2'] });
      expect(texto()).toContain('Sugestão com erros, não salva');
      expect(texto()).toContain('A regra não casa com 1 de 2');
      expect(texto()).not.toContain('Regra sugerida, ainda não salva');
    });
  });
});
