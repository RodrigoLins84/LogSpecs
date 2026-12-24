import { Component, computed, inject, linkedSignal, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { ConfirmationService } from 'primeng/api';
import { Button } from 'primeng/button';
import { ConfirmDialog } from 'primeng/confirmdialog';
import { Listbox } from 'primeng/listbox';
import { Select } from 'primeng/select';
import { Splitter } from 'primeng/splitter';
import { TabsModule } from 'primeng/tabs';

import { Api } from '../../api/api';
import { listarConjuntos, obterVersao } from '../../api/functions';
import { Carregando, Erro } from '../../compartilhado/estado';
import { Alteracao, Edicao, ItemEditado, Layout } from './edicao';
import { EditorBlocos } from './editor-blocos';
import { ConjuntoRegras, Item, TipoItem, TIPOS } from './modelo';
import { TEXTOS } from './modelos';
import { ComSaida } from './saida';

@Component({
  selector: 'app-regras',
  imports: [
    Button,
    Carregando,
    ConfirmDialog,
    EditorBlocos,
    Erro,
    FormsModule,
    Listbox,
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

  protected readonly tipos = TIPOS;
  protected readonly textos = TEXTOS;

  protected readonly conjuntos = rxResource({ stream: () => this.api.invoke(listarConjuntos) });
  protected readonly conjuntoId = linkedSignal<string | undefined>(() =>
    this.conjuntos.hasValue() ? this.conjuntos.value()[0]?.id : undefined,
  );
  private readonly aberto = computed(() =>
    this.conjuntos.hasValue()
      ? this.conjuntos.value().find((c) => c.id === this.conjuntoId())
      : undefined,
  );
  protected readonly versao = rxResource({
    params: () => {
      const conjunto = this.aberto();
      return conjunto && { id: conjunto.id, numero: conjunto.versaoAtual.numero };
    },
    stream: ({ params }) => this.api.invoke(obterVersao, params),
  });
  protected readonly edicao = linkedSignal<Edicao | undefined>(() => {
    if (!this.versao.hasValue()) {
      return undefined;
    }
    const { numero, regras, layout } = this.versao.value();
    return new Edicao(numero, regras as ConjuntoRegras, layout as Layout | undefined);
  });
  /** O que está na tela. */
  protected readonly visivel = computed(() => this.edicao());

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
    this.itens().map(({ chave, json }) => {
      const nome = ('nome' in json && json.nome) || json.id || '(sem id)';
      const detalhes = [
        ...(nome === json.id ? [] : [json.id]),
        ...('ativa' in json && json.ativa === false ? ['inativa'] : []),
      ];
      return { chave, nome, detalhe: detalhes.join(' · ') };
    }),
  );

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
      this.conjuntos.reload();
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
