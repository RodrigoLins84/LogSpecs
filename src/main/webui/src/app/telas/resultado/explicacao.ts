import { Component, computed, DestroyRef, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { Button } from 'primeng/button';
import { Message } from 'primeng/message';
import { Subscription } from 'rxjs';

import { Api } from '../../api/api';
import { explicarEventos } from '../../api/functions';
import { Explicacao } from '../../api/models';
import { Assistente } from '../../compartilhado/assistente';
import { mensagemDeErro } from '../../compartilhado/erros';
import { Carregando } from '../../compartilhado/estado';
import { quantidade } from '../../compartilhado/formatos';
import { Origem } from '../../compartilhado/origem';

const MAXIMO_DE_EVENTOS = 40;

/**
 * Botão que pede ao modelo a explicação de eventos, e a resposta. O texto do modelo entra sempre como texto, nunca
 * como HTML. Sair da tela desfaz o pedido.
 */
@Component({
  selector: 'app-explicacao',
  imports: [Button, Carregando, Message, RouterLink],
  template: `
    <div class="acao">
      <p-button
        label="Explicar"
        icon="pi pi-sparkles"
        size="small"
        [disabled]="!!assistente.motivo() || !!impedimento() || esperando()"
        (onClick)="explicar()"
      />
      <span class="discreto" role="status">
        {{ assistente.motivo() ?? impedimento() ?? selecao() }}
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
        <app-carregando texto="O modelo está escrevendo. Pode levar até 15 minutos." />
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
    @if (resposta(); as r) {
      <section aria-label="Explicação do modelo">
        @if (mudou()) {
          <p class="discreto">A seleção mudou depois deste pedido.</p>
        }
        <p class="texto" role="status">{{ r.texto }}</p>
        @if (r.cortada) {
          <p><strong>O modelo parou antes de terminar a resposta.</strong></p>
        }
        <p class="discreto">
          Escrito por {{ r.modelo }} a partir de {{ quantidade(r.linhas, 'linha', 'linhas') }} do
          log. Pode conter erros: confira antes de agir.
          @if (r.linhasFora > 0) {
            Ficaram de fora {{ quantidade(r.linhasFora, 'linha', 'linhas') }}, pelo limite de
            tamanho.
          }
          @if (r.linhasReduzidas > 0) {
            {{
              quantidade(
                r.linhasReduzidas,
                'linha longa foi enviada sem o final',
                'linhas longas foram enviadas sem o final'
              )
            }}.
          }
        </p>
      </section>
    }
  `,
  styles: `
    :host {
      display: flex;
      flex-direction: column;
      gap: 0.75rem;
      margin-block: 0.75rem;
    }
    .acao {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 0.75rem;
    }
    section {
      border: 1px solid var(--p-content-border-color);
      border-radius: var(--p-content-border-radius);
      padding: 0.75rem 1rem;
      max-width: 70rem;
    }
    p {
      margin: 0 0 0.5rem;
    }
    .texto {
      white-space: pre-wrap;
      overflow-wrap: anywhere;
    }
  `,
})
export class ExplicacaoDoModelo {
  private readonly api = inject(Api);
  private readonly destruicao = inject(DestroyRef);

  protected readonly assistente = inject(Assistente);

  readonly origem = input.required<Origem>();
  /** Ids ou, em um log contínuo, números de linhas. */
  readonly eventos = input.required<readonly number[]>();
  /** Aparece ao lado do botão quando dá para explicar. */
  readonly selecao = input('');

  protected readonly quantidade = quantidade;
  protected readonly impedimento = computed(() => {
    const total = this.eventos().length;
    if (total === 0) {
      return `Marque de 1 a ${MAXIMO_DE_EVENTOS} mensagens para explicar.`;
    }
    return total > MAXIMO_DE_EVENTOS
      ? `São ${total} mensagens marcadas, e o limite é ${MAXIMO_DE_EVENTOS}.`
      : undefined;
  });

  protected readonly esperando = signal(false);
  protected readonly falha = signal<string | undefined>(undefined);
  protected readonly resposta = signal<Explicacao | undefined>(undefined);
  private readonly pedidos = signal<readonly number[]>([]);
  protected readonly mudou = computed(
    () => [...this.pedidos()].sort().join() !== [...this.eventos()].sort().join(),
  );
  private pedido?: Subscription;

  constructor() {
    this.assistente.verificar();
  }

  protected explicar(): void {
    const eventos = [...this.eventos()];
    const origem = this.origem();
    const de = 'logId' in origem ? { logId: origem.logId } : origem;
    this.esperando.set(true);
    this.falha.set(undefined);
    this.resposta.set(undefined);
    this.pedidos.set(eventos);
    this.pedido = this.api
      .invoke(explicarEventos, { body: { ...de, eventos } })
      .pipe(takeUntilDestroyed(this.destruicao))
      .subscribe({
        next: (resposta) => {
          this.esperando.set(false);
          this.resposta.set(resposta);
        },
        error: (e: unknown) => {
          this.esperando.set(false);
          this.falha.set(mensagemDeErro(e));
        },
      });
  }

  /** Fecha o pedido ao servidor, que fecha o do modelo. */
  protected cancelar(): void {
    this.pedido?.unsubscribe();
    this.esperando.set(false);
  }
}
