import {
  Component,
  computed,
  effect,
  inject,
  input,
  linkedSignal,
  signal,
  untracked,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { Button } from 'primeng/button';
import { Message } from 'primeng/message';
import { catchError, EMPTY, exhaustMap, Observable, Subscription, takeWhile, timer } from 'rxjs';

import { Api } from '../../api/api';
import {
  cancelarRelatorioDescritivo,
  gerarRelatorioDescritivo,
  obterAndamentoDoRelatorio,
} from '../../api/functions';
import { AndamentoDoRelatorio, RelatorioDescritivo } from '../../api/models';
import { Assistente } from '../../compartilhado/assistente';
import { mensagemDeErro } from '../../compartilhado/erros';
import { Carregando } from '../../compartilhado/estado';
import { instante } from '../../compartilhado/formatos';

const INTERVALO = 2000;

/**
 * Botão que pede ao modelo o relatório da análise, e o último gerado, que fica gravado. O texto do modelo entra sempre
 * como texto, nunca como HTML. O servidor cuida do modelo, e esta tela só pergunta se já terminou: dá para sair dela
 * ou recarregar a página durante a espera.
 */
@Component({
  selector: 'app-relatorio-do-modelo',
  imports: [Button, Carregando, Message, RouterLink],
  template: `
    <h2 id="titulo-relatorio-do-modelo">Relatório do modelo</h2>
    <div class="acao">
      <p-button
        [label]="relatorio() ? 'Gerar de novo' : 'Gerar relatório'"
        icon="pi pi-sparkles"
        size="small"
        [disabled]="!!assistente.motivo() || esperando()"
        (onClick)="gerar()"
      />
      <span class="discreto" role="status">
        {{
          assistente.motivo() ??
            'O modelo do LM Studio recebe os números desta análise, e não as linhas do log.'
        }}
      </span>
      @if (assistente.motivo() && !assistente.verificando()) {
        <p-button
          label="Verificar de novo"
          icon="pi pi-refresh"
          size="small"
          [text]="true"
          (onClick)="assistente.verificar()"
        />
        <a routerLink="/configuracoes">Configurações do LLM</a>
      }
    </div>
    @if (esperando()) {
      <div class="acao">
        <app-carregando
          texto="O modelo está raciocinando e escrevendo. Pode levar até 15 minutos. Você pode sair desta tela."
        />
        <p-button
          label="Cancelar"
          icon="pi pi-times"
          size="small"
          severity="secondary"
          [outlined]="true"
          (onClick)="cancelar()"
        />
      </div>
    }
    @if (falha(); as f) {
      <p-message severity="error" icon="pi pi-times-circle" [text]="f" />
    }
    @if (relatorio(); as r) {
      <div class="relatorio">
        <p class="texto" role="status">{{ r.texto }}</p>
        @if (r.cortado) {
          <p><strong>O modelo parou antes de terminar o relatório.</strong></p>
        }
        <p class="discreto">
          Escrito por {{ r.modelo }} em {{ instante(r.geradoEm) }}. Pode conter erros: confira com
          os números desta tela antes de agir.
        </p>
      </div>
    }
  `,
  styles: `
    :host {
      display: flex;
      flex-direction: column;
      gap: 0.75rem;
      margin-block: 1rem;
    }
    h2,
    p {
      margin: 0;
    }
    .acao {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 0.75rem;
    }
    .relatorio {
      display: flex;
      flex-direction: column;
      gap: 0.75rem;
      border: 1px solid var(--p-content-border-color);
      border-radius: var(--p-content-border-radius);
      padding: 0.75rem 1rem;
      max-width: 70rem;
    }
    .texto {
      white-space: pre-wrap;
      overflow-wrap: anywhere;
    }
  `,
  host: { role: 'region', 'aria-labelledby': 'titulo-relatorio-do-modelo' },
})
export class RelatorioDoModelo {
  private readonly api = inject(Api);

  protected readonly assistente = inject(Assistente);
  protected readonly instante = instante;

  readonly analiseId = input.required<string>();
  /** O último gerado, se houver. */
  readonly gravado = input<RelatorioDescritivo>();

  /** O anterior continua na tela até o novo chegar: uma falha não o perde. */
  protected readonly relatorio = linkedSignal(() => this.gravado());
  private readonly andamento = linkedSignal<string, AndamentoDoRelatorio | undefined>({
    source: this.analiseId,
    computation: () => undefined,
  });
  private readonly enviando = signal(false);
  protected readonly esperando = computed(
    () => this.enviando() || this.andamento()?.situacao === 'EM_ANDAMENTO',
  );
  protected readonly falha = signal<string | undefined>(undefined);
  private consulta?: Subscription;

  constructor() {
    this.assistente.verificar();
    // Ao abrir, pode haver um pedido feito antes de sair da tela.
    effect((aoLimpar) => {
      const id = this.analiseId();
      untracked(() => {
        this.falha.set(undefined);
        this.acompanhar(id, 0);
      });
      aoLimpar(() => this.consulta?.unsubscribe());
    });
  }

  protected gerar(): void {
    const id = this.analiseId();
    this.pedir(this.api.invoke(gerarRelatorioDescritivo, { id }), (andamento) => {
      this.andamento.set(andamento);
      this.acompanhar(id, INTERVALO);
    });
  }

  /** O servidor fecha a conexão com o modelo. */
  protected cancelar(): void {
    const id = this.analiseId();
    this.pedir(this.api.invoke(cancelarRelatorioDescritivo, { id }), () =>
      this.andamento.set(undefined),
    );
  }

  private pedir<T>(pedido: Observable<T>, aoResponder: (resposta: T) => void): void {
    const id = this.analiseId();
    this.consulta?.unsubscribe();
    this.falha.set(undefined);
    this.enviando.set(true);
    pedido.subscribe({
      next: (resposta) => {
        this.enviando.set(false);
        if (id === this.analiseId()) {
          aoResponder(resposta);
        }
      },
      error: (e: unknown) => {
        this.enviando.set(false);
        this.falha.set(mensagemDeErro(e));
        if (this.andamento()?.situacao === 'EM_ANDAMENTO') {
          this.acompanhar(id, INTERVALO);
        }
      },
    });
  }

  private acompanhar(id: string, espera: number): void {
    this.consulta?.unsubscribe();
    this.consulta = timer(espera, INTERVALO)
      .pipe(
        exhaustMap(() =>
          this.api.invoke(obterAndamentoDoRelatorio, { id }).pipe(
            // Sem resposta, continua perguntando: o modelo pode ainda estar trabalhando.
            catchError((e: unknown) => {
              this.falha.set(mensagemDeErro(e));
              return EMPTY;
            }),
          ),
        ),
        takeWhile((andamento) => andamento.situacao === 'EM_ANDAMENTO', true),
      )
      .subscribe((andamento) => this.receber(andamento));
  }

  private receber(andamento: AndamentoDoRelatorio): void {
    const sumiu = andamento.situacao === 'NENHUM' && this.andamento()?.situacao === 'EM_ANDAMENTO';
    this.andamento.set(andamento);
    this.falha.set(
      sumiu
        ? 'O relatório foi cancelado em outra janela ou se perdeu porque o logspec reiniciou.'
        : andamento.erro,
    );
    if (andamento.relatorio) {
      this.relatorio.set(andamento.relatorio);
    }
  }
}
