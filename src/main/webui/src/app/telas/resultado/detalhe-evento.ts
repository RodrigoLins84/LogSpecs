import { Component, inject, input, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { Dialog } from 'primeng/dialog';

import { Api } from '../../api/api';
import { obterEvento } from '../../api/functions';
import { Carregando, Erro } from '../../compartilhado/estado';
import { EtiquetaSeveridade } from '../../compartilhado/etiquetas';
import { campos, horarioDoLog, quantidade } from '../../compartilhado/formatos';
import { ExplicacaoDoModelo } from './explicacao';
import { Nomes } from './nomes';

/** Todas as linhas de um evento, em uma janela. O texto do log entra sempre como texto, nunca como HTML. */
@Component({
  selector: 'app-detalhe-evento',
  imports: [Carregando, Dialog, Erro, EtiquetaSeveridade, ExplicacaoDoModelo],
  template: `
    <p-dialog
      header="Detalhe do evento"
      [visible]="eventoId() !== undefined"
      (visibleChange)="fechar($event)"
      [modal]="true"
      [draggable]="false"
      [resizable]="false"
      [dismissableMask]="true"
      [style]="{ width: '70rem', maxWidth: '95vw' }"
      (onHide)="devolverFoco()"
    >
      @if (evento.error(); as erro) {
        <app-erro [erro]="erro" (tentar)="evento.reload()" />
      } @else if (evento.hasValue()) {
        @let e = evento.value().evento;
        <dl>
          <dt>Severidade</dt>
          <dd><app-severidade [severidade]="e.severidade" /></dd>
          <dt>Horário</dt>
          <dd>{{ horarioDoLog(e.ocorridoEm) }}</dd>
          <dt>Origem</dt>
          <dd>{{ e.host }}, {{ e.processo }}{{ e.pid ? '[' + e.pid + ']' : '' }}</dd>
          <dt>Regra</dt>
          <dd>{{ e.regra ? nomes().regra(e.regra) : 'Nenhuma' }} ({{ e.categoria }})</dd>
          @if (campos(e.campos); as texto) {
            <dt>Campos</dt>
            <dd class="log">{{ texto }}</dd>
          }
          @if (e.repeticoes > 1) {
            <dt>Repetições</dt>
            <dd>{{ e.repeticoes }}</dd>
          }
        </dl>
        <h2>{{ quantidade(e.quantidadeLinhas, 'linha', 'linhas') }} do log</h2>
        <!-- Com foco, para rolar pelo teclado -->
        <div class="linhas log" tabindex="0" role="region" aria-label="Linhas do log">
          @for (linha of evento.value().linhas; track $index) {
            <div class="linha">
              <span class="numero">{{ linha.numero }}</span><span class="texto">{{
                linha.texto
              }}</span>
            </div>
          }
        </div>
        <app-explicacao [origem]="{ analiseId: analiseId() }" [eventos]="[e.id]" />
      } @else {
        <app-carregando />
      }
    </p-dialog>
  `,
  styles: `
    dl {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: 0.4rem 1rem;
      margin: 0;
    }
    dt {
      font-weight: 600;
    }
    dd {
      margin: 0;
    }
    .linhas {
      max-height: 50vh;
      overflow: auto;
      border: 1px solid var(--p-content-border-color);
      border-radius: var(--p-content-border-radius);
      padding: 0.5rem;
    }
    .linha {
      display: flex;
      gap: 1rem;
    }
    .numero {
      min-width: 4ch;
      text-align: right;
      color: var(--p-text-muted-color);
      user-select: none;
    }
    .texto {
      flex: 1;
      white-space: pre-wrap;
      tab-size: 4;
    }
  `,
})
export class DetalheEvento {
  private readonly api = inject(Api);
  readonly analiseId = input.required<string>();
  readonly nomes = input.required<Nomes>();
  protected readonly eventoId = signal<number | undefined>(undefined);

  protected readonly horarioDoLog = horarioDoLog;
  protected readonly campos = campos;
  protected readonly quantidade = quantidade;

  protected readonly evento = rxResource({
    params: () => {
      const eventoId = this.eventoId();
      return eventoId === undefined ? undefined : { id: this.analiseId(), eventoId };
    },
    stream: ({ params }) => this.api.invoke(obterEvento, params),
  });
  private botao?: HTMLElement;

  /** Chamado antes de abrir, por quem abre: depois disso o foco já está na janela. */
  abrir(eventoId: number): void {
    this.botao = document.activeElement as HTMLElement;
    this.eventoId.set(eventoId);
  }

  protected fechar(visivel: boolean): void {
    if (!visivel) {
      this.eventoId.set(undefined);
    }
  }

  protected devolverFoco(): void {
    this.botao?.focus();
  }
}
