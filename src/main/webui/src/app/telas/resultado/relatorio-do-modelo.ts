import { Component, DestroyRef, inject, input, linkedSignal, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { Button } from 'primeng/button';
import { Message } from 'primeng/message';
import { Subscription } from 'rxjs';

import { Api } from '../../api/api';
import { gerarRelatorioDescritivo } from '../../api/functions';
import { RelatorioDescritivo } from '../../api/models';
import { Assistente } from '../../compartilhado/assistente';
import { mensagemDeErro } from '../../compartilhado/erros';
import { Carregando } from '../../compartilhado/estado';
import { instante } from '../../compartilhado/formatos';

/**
 * Botão que pede ao modelo o relatório da análise, e o último gerado, que fica gravado. O texto do modelo entra sempre
 * como texto, nunca como HTML. Sair da tela desfaz o pedido.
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
          texto="O modelo está escrevendo. Pode levar até 3 minutos. Sair desta tela cancela."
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
  private readonly destruicao = inject(DestroyRef);

  protected readonly assistente = inject(Assistente);
  protected readonly instante = instante;

  readonly analiseId = input.required<string>();
  /** O último gerado, se houver. */
  readonly gravado = input<RelatorioDescritivo>();

  protected readonly relatorio = linkedSignal(() => this.gravado());
  protected readonly esperando = signal(false);
  protected readonly falha = signal<string | undefined>(undefined);
  private pedido?: Subscription;

  constructor() {
    this.assistente.verificar();
  }

  /** O anterior continua na tela até o novo chegar: uma falha não o perde. */
  protected gerar(): void {
    this.esperando.set(true);
    this.falha.set(undefined);
    this.pedido = this.api
      .invoke(gerarRelatorioDescritivo, { id: this.analiseId() })
      .pipe(takeUntilDestroyed(this.destruicao))
      .subscribe({
        next: (relatorio) => {
          this.esperando.set(false);
          this.relatorio.set(relatorio);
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
