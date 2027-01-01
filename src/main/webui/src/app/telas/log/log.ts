import {
  Component,
  computed,
  DestroyRef,
  effect,
  inject,
  input,
  linkedSignal,
  viewChild,
} from '@angular/core';
import { rxResource, takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { ConfirmationService } from 'primeng/api';
import { Button } from 'primeng/button';
import { ConfirmDialog } from 'primeng/confirmdialog';
import { InputText } from 'primeng/inputtext';
import { Message } from 'primeng/message';
import { MultiSelect } from 'primeng/multiselect';
import { TableLazyLoadEvent, TableModule } from 'primeng/table';
import { filter } from 'rxjs';

import { Api } from '../../api/api';
import {
  analisarPeriodo,
  contarLinhasDoLog,
  contarLinhasPorSeveridade,
  listarLinhasDoLog,
  obterLog,
  reprocessarPeriodo,
} from '../../api/functions';
import {
  ContagemPorSeveridade,
  PaginaDeLinhas,
  Severidade,
  SituacaoDaLinha,
} from '../../api/models';
import { perguntar } from '../../compartilhado/confirmacao';
import { mensagemDeErro } from '../../compartilhado/erros';
import { Carregando, Erro } from '../../compartilhado/estado';
import {
  EtiquetaSeveridade,
  EtiquetaSituacaoDaLinha,
  quantidadeNaSeveridade,
  quantidadeNaSituacao,
  SEVERIDADES,
  SITUACOES_DA_LINHA,
} from '../../compartilhado/etiquetas';
import { horarioDoLog, numero, periodoDoLog, quantidade } from '../../compartilhado/formatos';
import { recarregarEnquanto } from '../../compartilhado/recarga';
import { DetalheDaLinha } from './detalhe-da-linha';
import { SumarioDeLogs } from './sumario-de-logs';
import {
  diaDe,
  normalizar,
  paginaDoPeriodo,
  paraConsulta,
  Periodo,
  quantasPaginas,
} from './periodo';

/** Enquanto houver linhas à espera das regras, a tela se atualiza nesse intervalo. */
const INTERVALO = 5000;

interface Campos {
  de: string;
  ate: string;
  situacoes: SituacaoDaLinha[];
  severidades: Severidade[];
  texto: string;
}

/** Linhas de um log. O período e os filtros ficam no endereço; as linhas vêm em páginas de até 24 horas. */
@Component({
  selector: 'app-log',
  imports: [
    Button,
    Carregando,
    ConfirmDialog,
    DetalheDaLinha,
    Erro,
    EtiquetaSeveridade,
    EtiquetaSituacaoDaLinha,
    FormsModule,
    InputText,
    Message,
    MultiSelect,
    RouterLink,
    SumarioDeLogs,
    TableModule,
  ],
  providers: [ConfirmationService],
  templateUrl: './log.html',
  styleUrl: './log.css',
})
export class Log {
  private readonly api = inject(Api);
  private readonly roteador = inject(Router);
  private readonly confirmacao = inject(ConfirmationService);
  private readonly destruicao = inject(DestroyRef);
  protected readonly detalhe = viewChild.required(DetalheDaLinha);

  /** Do endereço. */
  readonly id = input.required<string>();
  readonly de = input<string>();
  readonly ate = input<string>();
  /** Página de até 24 horas do período, a partir de 1. */
  readonly pagina = input<string>();
  /** Separadas por vírgula. */
  readonly situacao = input<string>();
  /** Separadas por vírgula. */
  readonly severidade = input<string>();
  readonly texto = input<string>();

  protected readonly opcoes = SITUACOES_DA_LINHA;
  protected readonly opcoesDeSeveridade = SEVERIDADES;
  protected readonly horarioDoLog = horarioDoLog;
  protected readonly quantidade = quantidade;
  protected readonly numero = numero;

  protected readonly log = rxResource({
    params: () => this.id(),
    stream: ({ params }) => this.api.invoke(obterLog, { id: params }),
  });
  protected readonly periodo = computed<Periodo | undefined>(() => {
    const [de, ate] = [normalizar(this.de()), normalizar(this.ate())];
    return de && ate && de <= ate ? { de, ate } : undefined;
  });
  protected readonly situacoes = computed(() =>
    (this.situacao() ?? '')
      .split(',')
      .filter((s): s is SituacaoDaLinha => SITUACOES_DA_LINHA.some((o) => o.valor === s)),
  );
  protected readonly severidades = computed(() =>
    (this.severidade() ?? '')
      .split(',')
      .filter((s): s is Severidade => SEVERIDADES.some((o) => o.valor === s)),
  );
  protected readonly filtrando = computed(
    () => this.situacoes().length > 0 || this.severidades().length > 0 || !!this.texto(),
  );

  /** O que está nos campos. Só vale depois de "Mostrar". */
  protected readonly rascunho = linkedSignal<Campos>(() => ({
    de: this.periodo()?.de ?? '',
    ate: this.periodo()?.ate ?? '',
    situacoes: this.situacoes(),
    severidades: this.severidades(),
    texto: this.texto() ?? '',
  }));
  // A barra lateral troca o log sem recriar a tela: o que era do anterior não pode ficar.
  protected readonly erroNoPeriodo = linkedSignal<string, string | undefined>({
    source: this.id,
    computation: () => undefined,
  });
  protected readonly aviso = linkedSignal<string, { texto: string; erro: boolean } | undefined>({
    source: this.id,
    computation: () => undefined,
  });
  protected readonly reprocessando = linkedSignal({ source: this.id, computation: () => false });
  protected readonly analisando = linkedSignal({ source: this.id, computation: () => false });

  protected readonly janela = computed(() => {
    const periodo = this.periodo();
    if (!periodo) {
      return undefined;
    }
    const total = quantasPaginas(periodo);
    const pedida = Math.trunc(Number(this.pagina() ?? 1)) || 1;
    const numero = Math.min(Math.max(pedida, 1), total);
    const limites = paginaDoPeriodo(periodo, numero);
    return { numero, total, limites, texto: periodoDoLog(limites.de, limites.ate) };
  });
  /** Do período inteiro, sem os outros filtros: a soma da legenda é sempre o total dele. */
  protected readonly contagem = rxResource({
    params: () => {
      const periodo = this.periodo();
      return periodo && { id: this.id(), ...paraConsulta(periodo) };
    },
    stream: ({ params }) => this.api.invoke(contarLinhasDoLog, params),
  });
  protected readonly legenda = computed(() => {
    const contagem = this.contagem.hasValue() ? this.contagem.value() : undefined;
    return (
      contagem && {
        total: contagem.total,
        semRegra: contagem.semRegra > 0,
        itens: SITUACOES_DA_LINHA.map((s) => ({
          valor: s.valor,
          quantidade: quantidadeNaSituacao(contagem, s.valor),
        })),
      }
    );
  });

  /** Conta de novo a cada contagem nova, para as duas linhas do resumo não se contradizerem. */
  protected readonly contagemPorSeveridade = rxResource({
    params: () => {
      const periodo = this.periodo();
      return periodo && this.contagem.hasValue()
        ? { pedido: { id: this.id(), ...paraConsulta(periodo) }, contagem: this.contagem.value() }
        : undefined;
    },
    stream: ({ params }) => this.api.invoke(contarLinhasPorSeveridade, params.pedido),
  });
  /** Ao se atualizar, a anterior fica na tela, mas só se for do mesmo período. */
  private readonly porSeveridade = linkedSignal<
    { periodo?: Periodo; contagem?: ContagemPorSeveridade },
    { periodo?: Periodo; contagem?: ContagemPorSeveridade }
  >({
    source: () => ({
      periodo: this.periodo(),
      contagem: this.contagemPorSeveridade.hasValue()
        ? this.contagemPorSeveridade.value()
        : undefined,
    }),
    computation: (nova, anterior) =>
      !nova.contagem && anterior && anterior.value.periodo === nova.periodo ? anterior.value : nova,
  });
  protected readonly resumoPorSeveridade = computed(() => {
    const contagem = this.porSeveridade().contagem;
    return (
      contagem && {
        itens: SEVERIDADES.map(({ valor }) => ({
          valor,
          quantidade: quantidadeNaSeveridade(contagem, valor),
        })),
        semSeveridade: contagem.semSeveridade,
      }
    );
  });

  private readonly consulta = computed(() => {
    const janela = this.janela();
    const situacoes = this.situacoes();
    const severidades = this.severidades();
    return (
      janela && {
        id: this.id(),
        ...paraConsulta(janela.limites),
        situacao: situacoes.length ? situacoes : undefined,
        severidade: severidades.length ? severidades : undefined,
        texto: this.texto() || undefined,
      }
    );
  });
  /** Outra página de 24 horas ou outro filtro volta para as primeiras linhas. */
  protected readonly posicao = linkedSignal<unknown, { primeiro: number; tamanho: number }>({
    source: this.consulta,
    computation: (_, anterior) => ({ primeiro: 0, tamanho: anterior?.value.tamanho ?? 200 }),
  });
  protected readonly linhas = rxResource({
    params: () => {
      const { primeiro, tamanho } = this.posicao();
      const consulta = this.consulta();
      return consulta && { ...consulta, pagina: Math.floor(primeiro / tamanho), tamanho };
    },
    stream: ({ params }) => this.api.invoke(listarLinhasDoLog, params),
  });
  /** As linhas anteriores ficam na tela enquanto as próximas não chegam, mas só se forem do mesmo log. */
  protected readonly visiveis = linkedSignal<
    { id: string; novas?: PaginaDeLinhas },
    PaginaDeLinhas | undefined
  >({
    source: () => ({
      id: this.id(),
      novas: this.linhas.hasValue() ? this.linhas.value() : undefined,
    }),
    computation: ({ id, novas }, anterior) =>
      novas ?? (anterior?.source.id === id ? anterior.value : undefined),
  });

  constructor() {
    // Sem período no endereço, ou com um que não existe, abre o último dia que tem linhas.
    effect(() => {
      const log = this.log.hasValue() ? this.log.value() : undefined;
      if (!this.periodo() && log?.periodo) {
        void this.navegar({ ...diaDe(log.periodo.fim), pagina: null }, true);
      }
    });
    const haPendentes = () => this.contagem.hasValue() && this.contagem.value().naoProcessadas > 0;
    recarregarEnquanto(this.contagem, haPendentes, INTERVALO);
    recarregarEnquanto(this.linhas, haPendentes, INTERVALO);
  }

  protected mudar(parte: Partial<Campos>): void {
    this.rascunho.update((r) => ({ ...r, ...parte }));
  }

  protected mostrar(): void {
    const { de, ate, situacoes, severidades, texto } = this.rascunho();
    const [inicio, fim] = [normalizar(de), normalizar(ate)];
    if (!inicio || !fim) {
      this.erroNoPeriodo.set('Informe a data inicial e a final.');
      return;
    }
    if (fim < inicio) {
      this.erroNoPeriodo.set('A data final não pode ser antes da inicial.');
      return;
    }
    this.erroNoPeriodo.set(undefined);
    this.aviso.set(undefined);
    void this.navegar({
      de: inicio,
      ate: fim,
      pagina: null,
      situacao: situacoes.join(',') || null,
      severidade: severidades.join(',') || null,
      texto: texto || null,
    });
  }

  protected limparFiltros(): void {
    void this.navegar({ situacao: null, severidade: null, texto: null });
  }

  protected irPara(pagina: number): void {
    void this.navegar({ pagina: pagina === 1 ? null : pagina });
  }

  protected atualizar(): void {
    this.contagem.reload();
    this.linhas.reload();
  }

  protected paginar(evento: TableLazyLoadEvent): void {
    const nova = { primeiro: evento.first ?? 0, tamanho: evento.rows ?? 200 };
    const atual = this.posicao();
    if (nova.primeiro !== atual.primeiro || nova.tamanho !== atual.tamanho) {
      this.posicao.set(nova);
    }
  }

  /** O período inteiro, sem os filtros: sem todas as linhas, heartbeats e rajadas dariam resultados errados. */
  protected analisar(periodo: Periodo): void {
    const log = this.id();
    this.aviso.set(undefined);
    this.analisando.set(true);
    this.api
      .invoke(analisarPeriodo, { id: log, body: paraConsulta(periodo) })
      .pipe(
        takeUntilDestroyed(this.destruicao),
        filter(() => this.id() === log),
      )
      .subscribe({
        next: ({ id }) => {
          this.analisando.set(false);
          void this.roteador.navigate(['/analises', id]);
        },
        error: (e: unknown) => {
          if (this.id() === log) {
            this.analisando.set(false);
            this.aviso.set({ texto: mensagemDeErro(e), erro: true });
          }
        },
      });
  }

  protected reprocessar(periodo: Periodo, total: number): void {
    this.confirmacao.confirm(
      perguntar(
        'Reprocessar período',
        `Aplicar de novo as regras a ${quantidade(total, 'linha', 'linhas')}, de ` +
          `${periodoDoLog(periodo.de, periodo.ate)}? Vale a versão mais nova das regras. Os eventos do ` +
          'período são apagados e refeitos, e o período pode aumentar para não partir nenhum deles.',
        'Reprocessar',
        () => this.confirmarReprocessamento(periodo),
      ),
    );
  }

  private confirmarReprocessamento(periodo: Periodo): void {
    const log = this.id();
    this.aviso.set(undefined);
    this.reprocessando.set(true);
    this.api.invoke(reprocessarPeriodo, { id: log, body: paraConsulta(periodo) }).subscribe({
      next: ({ de, ate, linhas }) =>
        this.terminarReprocessamento(
          log,
          de && ate
            ? `Reprocessando ${quantidade(linhas, 'linha', 'linhas')}, de ${periodoDoLog(de, ate)}. ` +
                'Esta tela se atualiza sozinha.'
            : 'Não há linhas neste período.',
          false,
        ),
      error: (e: unknown) => this.terminarReprocessamento(log, mensagemDeErro(e), true),
    });
  }

  private terminarReprocessamento(log: string, texto: string, erro: boolean): void {
    if (this.id() !== log) {
      return;
    }
    this.reprocessando.set(false);
    this.aviso.set({ texto, erro });
    this.atualizar();
  }

  private navegar(queryParams: Record<string, unknown>, replaceUrl = false): Promise<boolean> {
    return this.roteador.navigate([], { queryParams, queryParamsHandling: 'merge', replaceUrl });
  }
}
