import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { providePrimeNG } from 'primeng/config';

import { ConjuntoRegras } from '../modelo';
import { PainelTeste } from './painel-teste';

const analise = (id: string, situacao: string) => ({
  id,
  situacao,
  dataReferencia: '2026-09-08',
  arquivos: [{ ordem: 0, nome: `${id}.log`, sha256: '', tamanho: 1 }],
  regras: { id: 'v', conjuntoId: 'c', conjunto: 'pi', numero: 1 },
  criadaEm: '2026-09-08T12:00:00Z',
});

const REGRAS = {
  versao: '1.0',
  nome: 'pi',
  regras: [{ id: 'a', nome: 'Regra A', padrao: [] }],
} as unknown as ConjuntoRegras;
const LINHA = 'Sep  7 21:40:01 h p: lendo 48';
const evento = (mudancas: object = {}) => ({
  linhas: [1],
  regra: 'a',
  categoria: 'X',
  severidade: 'INFO',
  mensagem: 'lendo 48',
  campos: { valor: '48' },
  destaques: [{ linha: 1, campo: 'valor', inicio: 27, fim: 29 }],
  ...mudancas,
});
const resultado = (texto: string, ...eventos: object[]) => ({
  linhas: [{ numero: 1, texto }],
  eventos,
  linhasSemCabecalho: 0,
});

describe('PainelTeste', () => {
  let tela: ComponentFixture<PainelTeste>;
  let http: HttpTestingController;
  const raiz = () => tela.nativeElement as HTMLElement;
  const texto = () => (raiz().textContent ?? '').replace(/\s+/g, ' ');

  async function atualizar(espera = 0): Promise<void> {
    await new Promise((r) => setTimeout(r, espera));
    tela.detectChanges();
    await new Promise((r) => setTimeout(r));
    tela.detectChanges();
  }

  async function clicar(nome: string): Promise<void> {
    const alvo = [...document.querySelectorAll('button')].find(
      (b) => b.textContent?.trim() === nome,
    );
    expect(alvo, nome).toBeTruthy();
    alvo?.click();
    await atualizar();
  }

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), providePrimeNG()],
    });
    http = TestBed.inject(HttpTestingController);
    tela = TestBed.createComponent(PainelTeste);
    tela.componentRef.setInput('conjunto', REGRAS);
    tela.componentRef.setInput('texto', '');
    await atualizar();
  });

  /** Para os testes que não olham o resultado: o pedido sai sozinho depois da espera. */
  async function responderAoTeste(): Promise<void> {
    await atualizar(450);
    http.expectOne('/api/regras/testar').flush(resultado('a'));
    await atualizar();
  }

  afterEach(() => http.verify());

  it('traz as linhas não reconhecidas da análise concluída mais nova', async () => {
    await clicar('Trazer de uma análise');
    http
      .expectOne('/api/analises')
      .flush([analise('na-fila', 'NA_FILA'), analise('nova', 'CONCLUIDA')]);
    await atualizar();
    await clicar('Trazer linhas');
    http
      .expectOne('/api/analises/nova/linhas?naoReconhecidos=true')
      .flush({ linhas: ['a', 'b'], eventos: 2, total: 9 });
    await atualizar();
    expect(tela.componentInstance.texto()).toBe('a\nb');
    expect(texto()).toContain('Vieram os primeiros 2 de 9 eventos.');
    expect(document.querySelector('[role=dialog]')).toBeNull();
    await responderAoTeste();
  });

  it('avisa quando não há eventos e mantém as linhas do painel', async () => {
    tela.componentRef.setInput('texto', 'minha linha');
    await responderAoTeste();
    await clicar('Trazer de uma análise');
    http.expectOne('/api/analises').flush([analise('nova', 'CONCLUIDA')]);
    await atualizar();
    await clicar('Trazer linhas');
    http
      .expectOne('/api/analises/nova/linhas?naoReconhecidos=true')
      .flush({ linhas: [], eventos: 0, total: 0 });
    await atualizar();
    expect(document.body.textContent).toContain('Nenhum evento com esses filtros.');
    expect(tela.componentInstance.texto()).toBe('minha linha');
  });

  it('recusa mais de 500 linhas', async () => {
    tela.componentRef.setInput('texto', 'a\n'.repeat(501));
    await atualizar();
    expect(texto()).toContain('São 501 linhas, e o teste aceita até 500');
  });

  it('testa as linhas com as regras em edição e diz qual reconheceu', async () => {
    tela.componentRef.setInput('texto', `${LINHA}\n`);
    await atualizar(450);
    const pedido = http.expectOne('/api/regras/testar');
    expect(pedido.request.body).toMatchObject({ regras: REGRAS, linhas: [LINHA] });
    pedido.flush({
      linhas: [
        { numero: 1, texto: 'solta' },
        { numero: 2, texto: LINHA },
      ],
      eventos: [evento({ linhas: [2] })],
      linhasSemCabecalho: 1,
    });
    await atualizar();
    expect(texto()).toContain('1soltaSem o cabeçalho do syslog');
    expect(texto()).toContain('Reconhecida por Regra A');
  });

  it('digitar rápido só faz um pedido e nunca mostra um resultado antigo', async () => {
    for (const parte of ['a', 'ab', 'abc']) {
      tela.componentRef.setInput('texto', parte);
      await atualizar(50);
    }
    await atualizar(450);
    const primeiro = http.expectOne('/api/regras/testar');
    expect(primeiro.request.body).toMatchObject({ linhas: ['abc'] });

    // Mudou com o pedido no ar: ele é cancelado na hora.
    tela.componentRef.setInput('texto', 'abcd');
    await atualizar();
    expect(primeiro.cancelled).toBe(true);
    await atualizar(450);
    http.expectOne('/api/regras/testar').flush(resultado('abcd', evento()));
    await atualizar();
    expect(texto()).toContain('Reconhecida por Regra A');

    // Mudar as regras esconde o resultado antes mesmo de o pedido novo sair.
    tela.componentRef.setInput('conjunto', { ...REGRAS, regras: [] });
    await atualizar();
    expect(texto()).not.toContain('Reconhecida');
    expect(texto()).toContain('Testando…');
    await atualizar(450);
    http.expectOne('/api/regras/testar').flush(resultado('abcd', evento({ regra: undefined })));
    await atualizar();
    expect(texto()).toContain('Nenhuma regra reconheceu');
  });

  it('separa erro nas regras de falha no servidor', async () => {
    tela.componentRef.setInput('texto', LINHA);
    await atualizar(450);
    http
      .expectOne('/api/regras/testar')
      .flush(
        { detail: 'As regras têm erros', erros: [{ caminho: 'nome' }] },
        { status: 400, statusText: 'Bad Request' },
      );
    await atualizar();
    expect(texto()).toContain('Corrija para ver o teste');

    tela.componentRef.setInput('conjunto', { ...REGRAS });
    await atualizar(450);
    http.expectOne('/api/regras/testar').error(new ProgressEvent('error'));
    await atualizar();
    expect(texto()).toContain('O servidor não respondeu');
    await clicar('Tentar de novo');
    await atualizar(450);
    http.expectOne('/api/regras/testar').flush(resultado(LINHA, evento()));
    await atualizar();
    expect(texto()).toContain('Reconhecida por Regra A');
  });

  it('destaca o valor no lugar certo e mostra HTML do log como texto', async () => {
    const linha = 'Sep  7 21:40:01 h p: <b>ação</b> 48';
    tela.componentRef.setInput('texto', linha);
    await atualizar(450);
    const inicio = linha.indexOf('48');
    http
      .expectOne('/api/regras/testar')
      .flush(
        resultado(
          linha,
          evento({ destaques: [{ linha: 1, campo: 'valor', inicio, fim: inicio + 2 }] }),
        ),
      );
    await atualizar();
    expect(raiz().querySelector('.texto')?.textContent).toBe(linha);
    expect(raiz().querySelector('.texto mark')?.textContent).toBe('48');
    expect(raiz().querySelector('.texto mark')?.getAttribute('title')).toBe('valor');
    expect(raiz().querySelector('dl')?.textContent).toContain('valor');
    expect(raiz().querySelector('.texto b')).toBeNull();
  });

  it('diz quando a regra aberta casa mas outra venceu, e destaca o que ela extrairia', async () => {
    const nova = { id: 'nova', nome: 'Nova', padrao: [] };
    tela.componentRef.setInput('regra', 'nova');
    tela.componentRef.setInput('texto', LINHA);
    const testar = async (mudanca: object, corpo: object) => {
      tela.componentRef.setInput('conjunto', {
        ...REGRAS,
        regras: [...REGRAS.regras, { ...nova, ...mudanca }],
      });
      await atualizar(450);
      const pedido = http.expectOne('/api/regras/testar');
      expect(pedido.request.body).toMatchObject({ regra: 'nova' });
      pedido.flush(resultado(LINHA, corpo));
      await atualizar();
    };
    const preterida = {
      campos: { lido: '48' },
      destaques: [{ linha: 1, campo: 'lido', inicio: 26, fim: 28 }],
    };
    await testar({}, evento({ regraTestada: preterida }));
    expect(texto()).toContain('Esta regra casa, mas "Regra A" venceu');
    expect(texto()).toContain('Esta regra reconheceu 0 de 1 evento.');
    expect(raiz().querySelector('.texto mark')?.getAttribute('title')).toBe('lido');

    await testar({ ativa: false }, evento({ regra: undefined, regraTestada: preterida }));
    expect(texto()).toContain('mas está inativa. Nenhuma regra reconheceu');

    await testar({}, evento({ regra: 'nova' }));
    expect(texto()).toContain('Reconhecida por esta regra');
    expect(texto()).toContain('Esta regra reconheceu 1 de 1 evento.');
  });
});
