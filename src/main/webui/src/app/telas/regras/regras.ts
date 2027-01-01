import {
  Component,
  computed,
  DestroyRef,
  effect,
  inject,
  input,
  linkedSignal,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { rxResource, takeUntilDestroyed, toObservable, toSignal } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { ConfirmationService } from 'primeng/api';
import { Button } from 'primeng/button';
import { ConfirmDialog } from 'primeng/confirmdialog';
import { InputText } from 'primeng/inputtext';
import { Listbox } from 'primeng/listbox';
import { Message } from 'primeng/message';
import { Select } from 'primeng/select';
import { Splitter } from 'primeng/splitter';
import { TabsModule } from 'primeng/tabs';
import { catchError, debounceTime, map, of, switchMap } from 'rxjs';

import { Api } from '../../api/api';
import {
  listarConjuntos,
  listarVersoes,
  obterSugestao,
  obterVersao,
  salvarVersao,
  validarRegras,
} from '../../api/functions';
import { Andamento, Conjunto, RegraSugerida, Versao } from '../../api/models';
import { mensagemDeErro } from '../../compartilhado/erros';
import { Carregando, Erro } from '../../compartilhado/estado';
import { instante } from '../../compartilhado/formatos';
import { AvisoSugestao } from './aviso-sugestao';
import { distribuir, ProblemaDoItem, Validacao } from './blocos/problemas';
import { Alteracao, Edicao, ItemEditado, Layout } from './edicao';
import { EditorBlocos } from './editor-blocos';
import { Historico } from './historico';
import { Agrupamento, ConjuntoRegras, Heartbeat, Item, Regra, TipoItem, TIPOS } from './modelo';
import { TEXTOS } from './modelos';
import { NovoConjunto } from './novo-conjunto';
import { ComSaida } from './saida';
import { AssistenteHeartbeat, Medida } from './teste/assistente-heartbeat';
import { PainelTeste } from './teste/painel-teste';

const ESPERA_PARA_VALIDAR = 400;

/** O período de um log contínuo em que estavam as linhas da sugestão. */
interface LogDaSugestao {
  id: string;
  periodo: { de: string; ate: string };
}

@Component({
  selector: 'app-regras',
  imports: [
    AssistenteHeartbeat,
    AvisoSugestao,
    Button,
    Carregando,
    ConfirmDialog,
    EditorBlocos,
    Erro,
    FormsModule,
    Historico,
    InputText,
    Listbox,
    Message,
    NovoConjunto,
    PainelTeste,
    RouterLink,
    Select,
    Splitter,
    TabsModule,
  ],
  providers: [ConfirmationService],
  templateUrl: './regras.html',
  styleUrl: './regras.css',
  host: { '(window:beforeunload)': 'aoFechar($event)' },
})
export class Regras implements ComSaida {
  private readonly api = inject(Api);
  private readonly confirmacao = inject(ConfirmationService);
  private readonly destruicao = inject(DestroyRef);
  private readonly roteador = inject(Router);

  /** Do endereço (`?sugestao=`): a regra que o modelo sugeriu, para abrir sem salvar. */
  readonly sugestao = input<string>();
  protected readonly mensagemDeErro = mensagemDeErro;

  protected readonly tipos = TIPOS;
  protected readonly textos = TEXTOS;

  protected readonly conjuntos = rxResource({ stream: () => this.api.invoke(listarConjuntos) });
  /** Continua no escolhido quando a lista muda, como ao criar um conjunto. */
  protected readonly conjuntoId = linkedSignal<readonly Conjunto[], string | undefined>({
    source: () => (this.conjuntos.hasValue() ? this.conjuntos.value() : []),
    computation: (lista, anterior) =>
      lista.some((c) => c.id === anterior?.value) ? anterior?.value : lista[0]?.id,
  });
  protected readonly criandoConjunto = signal(false);
  /** A versão atual do conjunto. O número vem do servidor: outra janela pode ter salvado. */
  protected readonly versao = rxResource({
    params: () => this.conjuntoId(),
    stream: ({ params: id }) =>
      this.api
        .invoke(listarVersoes, { id })
        .pipe(switchMap(([atual]) => this.api.invoke(obterVersao, { id, numero: atual.numero }))),
  });
  protected readonly edicao = linkedSignal<Edicao | undefined>(() =>
    this.versao.hasValue() ? edicaoDe(this.versao.value()) : undefined,
  );
  /** Versão antiga, só para leitura. A edição continua guardada enquanto ela está na tela. */
  protected readonly antiga = linkedSignal<
    Edicao | undefined,
    { edicao: Edicao; descricao: string } | undefined
  >({ source: this.edicao, computation: () => undefined });
  /** O que está na tela. */
  protected readonly visivel = computed(() => this.antiga()?.edicao ?? this.edicao());

  protected readonly tipo = signal<TipoItem>('regras');
  /** Item escolhido em cada aba. Sem escolha, vale o primeiro. */
  private readonly escolhas = signal<Partial<Record<TipoItem, number | null>>>({});
  protected readonly itens = computed(() => this.visivel()?.itens(this.tipo()) ?? []);
  protected readonly atual = computed<ItemEditado | undefined>(() => {
    const escolha = this.escolhas()[this.tipo()];
    return escolha === null
      ? undefined
      : (this.itens().find((i) => i.chave === escolha) ?? this.itens()[0]);
  });
  protected readonly posicao = computed(() =>
    this.itens().findIndex((i) => i.chave === this.atual()?.chave),
  );
  protected readonly opcoes = computed(() =>
    this.itens().map((item) => {
      const { chave, json } = item;
      const nome = ('nome' in json && json.nome) || json.id || '(sem id)';
      const detalhes = [
        ...(nome === json.id ? [] : [json.id]),
        ...('ativa' in json && json.ativa === false ? ['inativa'] : []),
      ];
      const erro = this.temErro(item);
      return {
        chave,
        nome,
        detalhe: detalhes.join(' · '),
        erro,
        rotulo: nome + (erro ? ', com erro' : ''),
      };
    }),
  );

  private readonly validacao = toSignal(
    toObservable(computed(() => this.edicao()?.conjunto())).pipe(
      debounceTime(ESPERA_PARA_VALIDAR),
      switchMap((conjunto) => (conjunto ? this.validar(conjunto) : of(undefined))),
    ),
  );
  protected readonly falhaAoValidar = computed(() => {
    const validacao = this.validacao();
    return validacao && 'erro' in validacao ? mensagemDeErro(validacao.erro) : undefined;
  });
  protected readonly problemasGerais = computed(() => {
    const validacao = this.validacao();
    return validacao && 'gerais' in validacao ? validacao.gerais : [];
  });
  /** Quantos problemas impedem salvar. */
  protected readonly impedimentos = computed(() => {
    const validacao = this.validacao();
    const locais = TIPOS.flatMap((t) => this.edicao()?.itens(t) ?? []).map(
      (i) => i.problemas.length,
    );
    return locais.reduce(
      (soma, n) => soma + n,
      validacao && 'erros' in validacao ? validacao.erros : 0,
    );
  });
  /** Itens com erro em cada aba. */
  protected readonly comErro = computed(
    () =>
      Object.fromEntries(
        TIPOS.map((t) => [
          t,
          (this.visivel()?.itens(t) ?? []).filter((i) => this.temErro(i)).length,
        ]),
      ) as Record<TipoItem, number>,
  );

  private readonly editor = viewChild(EditorBlocos);
  /** O heartbeat aberto, para o assistente. */
  protected readonly heartbeat = computed(() => {
    const item = this.atual();
    return item?.tipo === 'heartbeats' ? (item.json as Heartbeat) : undefined;
  });
  /** Linhas do teste ao vivo. */
  protected readonly linhasDeTeste = signal('');

  protected readonly comentario = signal('');
  protected readonly salvando = signal(false);
  protected readonly aviso = signal<
    { texto: string; erro: boolean; log?: LogDaSugestao } | undefined
  >(undefined);
  protected readonly historico = signal(false);

  protected readonly sugerida = rxResource({
    params: () => this.sugestao(),
    stream: ({ params: id }) => this.api.invoke(obterSugestao, { id }),
  });
  /** Id da sugestão que já entrou na edição. */
  protected readonly aberta = signal<string | undefined>(undefined);
  /** Para voltar e reprocessar depois de salvar. Só quando a sugestão veio de um log contínuo. */
  protected readonly logDaSugestao = signal<LogDaSugestao | undefined>(undefined);

  constructor() {
    // A sugestão entra quando ela, o conjunto e a versão dele tiverem chegado.
    effect(() => {
      const id = this.sugestao();
      const andamento = this.sugerida.hasValue() ? this.sugerida.value() : undefined;
      const pronta = andamento?.sugestao;
      const conjuntos = this.conjuntos.hasValue();
      const edicao = this.edicao();
      const versao = this.versao.hasValue() ? this.versao.value() : undefined;
      if (!id || !pronta || !conjuntos || this.aberta() === id) {
        return;
      }
      untracked(() => {
        if (this.conjuntoId() !== pronta.conjuntoId) {
          this.conjuntoId.set(pronta.conjuntoId);
        } else if (edicao && versao?.conjuntoId === pronta.conjuntoId) {
          this.abrirSugestao(edicao, pronta);
          this.aberta.set(id);
          this.logDaSugestao.set(logDe(andamento));
        }
      });
    });
  }

  private abrirSugestao(edicao: Edicao, sugestao: RegraSugerida): void {
    let regra = sugestao.regra as Regra;
    if (sugestao.agrupamento) {
      const grupo = edicao.criar('agrupamentos', sugestao.agrupamento as Agrupamento);
      // Se o id já existia, o agrupamento ganhou outro.
      regra = { ...regra, quando: { ...regra.quando, agrupamento: grupo.json.id } };
      this.escolhas.update((e) => ({ ...e, agrupamentos: grupo.chave }));
    }
    this.tipo.set('regras');
    this.escolher(edicao.criar('regras', regra).chave);
    this.linhasDeTeste.set(sugestao.linhas.join('\n'));
  }

  /** Tira a sugestão do endereço, para ela não voltar ao recarregar a página. O que já está na edição fica. */
  protected esquecerSugestao(): void {
    if (this.sugestao()) {
      void this.roteador.navigate([], { queryParams: {}, replaceUrl: true });
    }
  }

  private validar(conjunto: ConjuntoRegras) {
    const chaves = untracked(
      () =>
        Object.fromEntries(
          TIPOS.map((t) => [t, (this.edicao()?.itens(t) ?? []).map((i) => i.chave)]),
        ) as Record<TipoItem, number[]>,
    );
    return this.api.invoke(validarRegras, { body: conjunto }).pipe(
      map(({ problemas }): Validacao => distribuir(problemas, chaves)),
      catchError((erro: unknown) => of<Validacao>({ erro })),
    );
  }

  protected problemasDe(item: ItemEditado): readonly ProblemaDoItem[] {
    const validacao = this.validacao();
    return (validacao && 'porItem' in validacao && validacao.porItem.get(item.chave)) || [];
  }

  private temErro(item: ItemEditado): boolean {
    return item.problemas.length > 0 || this.problemasDe(item).some((p) => !p.aviso);
  }

  protected salvar(): void {
    const [edicao, id] = [this.edicao(), this.conjuntoId()];
    if (!edicao || !id || this.salvando()) {
      return;
    }
    const conjunto = edicao.conjunto();
    const comentario = this.comentario().trim();
    this.salvando.set(true);
    this.aviso.set(undefined);
    this.api
      .invoke(salvarVersao, {
        id,
        body: {
          versaoBase: edicao.numero(),
          regras: conjunto,
          layout: edicao.layout(),
          ...(comentario ? { comentario } : {}),
        },
      })
      .pipe(takeUntilDestroyed(this.destruicao))
      .subscribe({
        next: ({ numero }) => {
          edicao.salva(numero, conjunto);
          this.salvando.set(false);
          this.comentario.set('');
          this.esquecerSugestao();
          this.aviso.set({
            texto: `Versão ${numero} salva.`,
            erro: false,
            log: this.logDaSugestao(),
          });
          this.logDaSugestao.set(undefined);
        },
        error: (e: unknown) => {
          this.salvando.set(false);
          this.aviso.set({ texto: mensagemDeErro(e), erro: true });
        },
      });
  }

  protected abrirConjunto(novo: Conjunto): void {
    this.criandoConjunto.set(false);
    this.conjuntos.update((lista) =>
      [...(lista ?? []), novo].sort((a, b) => a.nome.localeCompare(b.nome, 'pt-BR')),
    );
    this.conjuntoId.set(novo.id);
    this.aviso.set({ texto: `Conjunto ${novo.nome} criado.`, erro: false });
  }

  protected abrirVersao(numero: number): void {
    const id = this.conjuntoId();
    this.historico.set(false);
    this.aviso.set(undefined);
    if (!id || numero === this.edicao()?.numero()) {
      this.antiga.set(undefined);
      return;
    }
    this.api
      .invoke(obterVersao, { id, numero })
      .pipe(takeUntilDestroyed(this.destruicao))
      .subscribe({
        next: (versao) => {
          if (id === this.conjuntoId()) {
            this.antiga.set({
              edicao: edicaoDe(versao),
              descricao: `Versão ${numero}, de ${instante(versao.criadoEm)}, só para leitura.`,
            });
          }
        },
        error: (e: unknown) => this.aviso.set({ texto: mensagemDeErro(e), erro: true }),
      });
  }

  /** Traz a versão aberta para a edição. Só vira uma versão nova ao salvar. */
  protected async usarVersao(antiga: Edicao): Promise<void> {
    const edicao = this.edicao();
    if (!edicao || (edicao.mudou() && !(await this.confirmarDescarte()))) {
      return;
    }
    // Uma versão mais nova que a da edição, salva em outra janela, passa a ser a base.
    const base = antiga.numero() > edicao.numero() ? antiga : edicao;
    this.edicao.set(new Edicao(base.numero(), base.original(), antiga.layout(), antiga.original()));
  }

  protected escolher(chave: number | null): void {
    this.escolhas.update((e) => ({ ...e, [this.tipo()]: chave }));
  }

  protected abrirAba(aba: string | number | undefined): void {
    this.tipo.set(aba as TipoItem);
  }

  protected criar(json: Item): void {
    const item = this.edicao()?.criar(this.tipo(), json as never);
    this.escolher(item?.chave ?? null);
  }

  protected alterar(item: ItemEditado, alteracao: Alteracao): void {
    this.edicao()?.alterar(item, alteracao);
  }

  protected usarMedida(medida: Medida): void {
    this.editor()?.preencherHeartbeat(medida);
  }

  protected mover(item: ItemEditado, passo: -1 | 1): void {
    this.escolher(item.chave);
    this.edicao()?.mover(item, passo);
  }

  protected async excluir(item: ItemEditado): Promise<void> {
    const nome = this.opcoes().find((o) => o.chave === item.chave)?.nome;
    if (
      await this.confirmar({
        titulo: 'Excluir item',
        texto: `Excluir "${nome}"? A exclusão só vale depois de salvar.`,
        botao: 'Excluir',
      })
    ) {
      const vizinho = this.itens()[this.posicao() + 1] ?? this.itens()[this.posicao() - 1];
      this.edicao()?.excluir(item);
      this.escolher(vizinho?.chave ?? null);
    }
  }

  protected async descartar(): Promise<void> {
    if (await this.confirmarDescarte()) {
      this.aviso.set(undefined);
      this.logDaSugestao.set(undefined);
      this.esquecerSugestao();
      this.versao.reload();
    }
  }

  podeSair(): boolean | Promise<boolean> {
    return !this.edicao()?.mudou() || this.confirmarDescarte();
  }

  protected aoFechar(evento: Event): void {
    if (this.edicao()?.mudou()) {
      evento.preventDefault();
    }
  }

  private confirmarDescarte(): Promise<boolean> {
    return this.confirmar({
      titulo: 'Mudanças não salvas',
      texto: 'As mudanças nas regras ainda não foram salvas. Descartar?',
      botao: 'Descartar',
    });
  }

  private confirmar({ titulo, texto, botao }: Record<'titulo' | 'texto' | 'botao', string>) {
    return new Promise<boolean>((responder) =>
      this.confirmacao.confirm({
        header: titulo,
        message: texto,
        acceptLabel: botao,
        rejectLabel: 'Cancelar',
        acceptButtonProps: { severity: 'danger' },
        rejectButtonProps: { severity: 'secondary', outlined: true },
        defaultFocus: 'reject',
        accept: () => responder(true),
        reject: () => responder(false),
      }),
    );
  }
}

function logDe({ logId, de, ate }: Partial<Andamento> = {}): LogDaSugestao | undefined {
  // O endereço da tela do log não leva as frações de segundo.
  return logId && de && ate
    ? { id: logId, periodo: { de: de.slice(0, 19), ate: ate.slice(0, 19) } }
    : undefined;
}

function edicaoDe({ numero, regras, layout }: Versao): Edicao {
  return new Edicao(numero, regras as ConjuntoRegras, layout as Layout | undefined);
}
