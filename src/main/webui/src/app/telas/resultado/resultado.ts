import { Component, computed, inject, input, linkedSignal, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { Router } from '@angular/router';
import { Button } from 'primeng/button';
import { Message } from 'primeng/message';
import { TabsModule } from 'primeng/tabs';

import { Api } from '../../api/api';
import { obterAnalise, obterRelatorio$Json, obterVersao } from '../../api/functions';
import { Carregando, Erro } from '../../compartilhado/estado';
import { pendente } from '../../compartilhado/etiquetas';
import { periodoDoLog } from '../../compartilhado/formatos';
import { recarregarEnquanto } from '../../compartilhado/recarga';
import { Comparacao } from './comparacao';
import { Eventos } from './eventos';
import { Filtro, SEM_FILTRO } from './filtro';
import { Heartbeats } from './heartbeats';
import { NaoReconhecidos } from './nao-reconhecidos';
import { Nomes } from './nomes';
import { Reprocessar } from './reprocessar';
import { Resumo } from './resumo';

const ABAS = [
  { valor: 'resumo', nome: 'Resumo' },
  { valor: 'eventos', nome: 'Eventos' },
  { valor: 'heartbeats', nome: 'Heartbeats' },
  { valor: 'nao-reconhecidos', nome: 'Não reconhecidos' },
] as const;
export type Aba = (typeof ABAS)[number]['valor'];

@Component({
  selector: 'app-resultado',
  imports: [
    Button,
    Carregando,
    Comparacao,
    Erro,
    Eventos,
    Heartbeats,
    Message,
    NaoReconhecidos,
    Reprocessar,
    Resumo,
    TabsModule,
  ],
  templateUrl: './resultado.html',
})
export class Resultado {
  private readonly api = inject(Api);
  private readonly roteador = inject(Router);

  /** Do endereço. */
  readonly id = input.required<string>();
  /** Do endereço (`?aba=`), para recarregar a página na mesma aba. */
  readonly aba = input<string>();
  /** Do endereço (`?comparar=`): a análise anterior, quando esta foi reprocessada. */
  readonly comparar = input<string>();

  protected readonly abas = ABAS;
  protected readonly abaAtual = computed<Aba>(
    () => ABAS.find((a) => a.valor === this.aba())?.valor ?? 'resumo',
  );
  /** Uma aba só consulta a API quando é aberta, e depois mantém a página e os filtros. */
  protected readonly abertas = linkedSignal<{ id: string; aba: Aba }, Set<Aba>>({
    source: () => ({ id: this.id(), aba: this.abaAtual() }),
    computation: ({ id, aba }, anterior) =>
      new Set([...(anterior?.source.id === id ? anterior.value : []), aba]),
  });
  protected readonly filtro = linkedSignal<string, Filtro>({
    source: this.id,
    computation: () => SEM_FILTRO,
  });
  protected readonly reprocessando = signal(false);

  protected readonly analise = rxResource({
    params: () => this.id(),
    stream: ({ params }) => this.api.invoke(obterAnalise, { id: params }),
  });
  protected readonly emAndamento = computed(
    () => this.analise.hasValue() && pendente(this.analise.value().situacao),
  );
  private readonly concluida = computed(() => {
    const analise = this.analise.hasValue() ? this.analise.value() : undefined;
    return analise?.situacao === 'CONCLUIDA' ? analise : undefined;
  });
  protected readonly relatorio = rxResource({
    params: () => this.concluida()?.id,
    stream: ({ params }) => this.api.invoke(obterRelatorio$Json, { id: params }),
  });
  /** Só melhora os nomes: sem ela, a tela avisa e mostra os ids. */
  protected readonly versao = rxResource({
    params: () => this.concluida()?.regras,
    stream: ({ params }) =>
      this.api.invoke(obterVersao, { id: params.conjuntoId, numero: params.numero }),
  });
  protected readonly nomes = computed(
    () => new Nomes(this.versao.hasValue() ? this.versao.value() : undefined),
  );
  protected readonly descricao = computed(() => {
    const a = this.analise.hasValue() ? this.analise.value() : undefined;
    return (
      a && {
        arquivos: a.arquivos.map((f) => f.nome).join(', '),
        periodo:
          a.inicioLog && a.fimLog ? periodoDoLog(a.inicioLog, a.fimLog) : 'sem horários no log',
        regras: `${a.regras.conjunto}, versão ${a.regras.numero}`,
      }
    );
  });

  constructor() {
    recarregarEnquanto(this.analise, this.emAndamento);
  }

  protected abrir(aba: string | number | undefined): void {
    void this.roteador.navigate([], {
      queryParams: { aba },
      queryParamsHandling: 'merge',
      replaceUrl: true,
    });
  }

  protected abrirReprocessada(id: string): void {
    this.reprocessando.set(false);
    void this.roteador.navigate(['/analises', id], { queryParams: { comparar: this.id() } });
  }

  protected fecharComparacao(): void {
    void this.roteador.navigate([], {
      queryParams: { comparar: null },
      queryParamsHandling: 'merge',
      replaceUrl: true,
    });
  }

  protected verEventos(filtro: Partial<Filtro>): void {
    this.filtro.set({ ...SEM_FILTRO, ...filtro });
    this.abrir('eventos');
  }
}
