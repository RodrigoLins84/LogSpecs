import { Component, computed, inject, input } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';

import { Api } from '../../api/api';
import { resumirLogs } from '../../api/functions';
import { Carregando, Erro } from '../../compartilhado/estado';
import { instante, numero, quantidade } from '../../compartilhado/formatos';

/** Os logs disponíveis, para trocar de um para outro sem voltar à lista. Os números são do log inteiro. */
@Component({
  selector: 'app-sumario-de-logs',
  imports: [Carregando, Erro, RouterLink],
  template: `
    <nav aria-labelledby="titulo-dos-logs">
      <h2 id="titulo-dos-logs">Logs disponíveis</h2>
      @if (logs.error(); as erro) {
        <app-erro [erro]="erro" (tentar)="logs.reload()" />
      } @else if (!logs.hasValue()) {
        <app-carregando />
      } @else {
        <ul>
          @for (l of itens(); track l.id) {
            <li>
              <a
                [routerLink]="['/logs', l.id]"
                [class.atual]="l.id === atual()"
                [attr.aria-current]="l.id === atual() ? 'page' : null"
              >
                <strong>{{ l.nome }}</strong>
                <span>{{ l.maquina }}</span>
                <span>{{ l.total }}</span>
                @if (l.semRegra) {
                  <span>{{ l.semRegra }} sem regra</span>
                }
                @if (l.naoProcessadas) {
                  <span>{{ l.naoProcessadas }} a processar</span>
                }
                <span>{{ l.recebido }}</span>
              </a>
            </li>
          }
        </ul>
      }
    </nav>
  `,
  styles: `
    h2 {
      margin-top: 0;
    }

    ul {
      list-style: none;
      margin: 0;
      padding: 0;
      display: flex;
      flex-direction: column;
      gap: 0.25rem;
    }

    a {
      display: flex;
      flex-direction: column;
      gap: 0.1rem;
      padding: 0.5rem 0.75rem;
      border-inline-start: 4px solid transparent;
      border-radius: var(--p-border-radius-sm);
      text-decoration: none;
      overflow-wrap: anywhere;
    }

    a span {
      font-size: 0.875rem;
      color: var(--p-text-color);
    }

    a:hover,
    .atual {
      background: var(--p-content-hover-background);
    }

    .atual {
      border-inline-start-color: var(--p-primary-color);
    }

    /* O contorno de foco, para fora, seria cortado pela rolagem. */
    a:focus-visible {
      outline-offset: -2px;
    }
  `,
})
export class SumarioDeLogs {
  private readonly api = inject(Api);

  /** Id do log aberto. */
  readonly atual = input.required<string>();

  protected readonly logs = rxResource({ stream: () => this.api.invoke(resumirLogs) });
  protected readonly itens = computed(() =>
    (this.logs.hasValue() ? this.logs.value() : []).map(({ log, linhas }) => ({
      id: log.id,
      nome: log.nome,
      maquina: log.maquina,
      total: quantidade(linhas.total, 'linha', 'linhas'),
      semRegra: linhas.semRegra > 0 ? numero(linhas.semRegra) : undefined,
      naoProcessadas: linhas.naoProcessadas > 0 ? numero(linhas.naoProcessadas) : undefined,
      recebido: log.ultimoRecebimento
        ? `Recebido em ${instante(log.ultimoRecebimento)}`
        : 'Nunca recebeu linhas',
    })),
  );

  recarregar(): void {
    this.logs.reload();
  }
}
