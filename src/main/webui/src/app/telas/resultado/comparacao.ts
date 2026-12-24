import { Component, computed, inject, input, output } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { Button } from 'primeng/button';

import { Api } from '../../api/api';
import { compararAnalises } from '../../api/functions';
import { Carregando, Erro } from '../../compartilhado/estado';
import { numero, quantidade } from '../../compartilhado/formatos';

/** O que mudou nos não reconhecidos em relação à análise de que esta foi reprocessada. */
@Component({
  selector: 'app-comparacao',
  imports: [Button, Carregando, Erro, RouterLink],
  template: `
    <section aria-label="Comparação">
      <div class="topo">
        <h2>
          @if (comparacao.hasValue()) {
            @let c = comparacao.value();
            Não reconhecidos: de {{ numero(c.antes) }} para {{ numero(c.depois) }}
          } @else {
            Comparação com a análise anterior
          }
        </h2>
        <span>
          <a [routerLink]="['/analises', com()]">Ver a análise anterior</a>
          <p-button
            icon="pi pi-times"
            size="small"
            severity="secondary"
            [text]="true"
            ariaLabel="Fechar a comparação"
            (onClick)="fechar.emit()"
          />
        </span>
      </div>
      @if (comparacao.error(); as erro) {
        <app-erro [erro]="erro" (tentar)="comparacao.reload()" />
      } @else if (!comparacao.hasValue()) {
        <app-carregando texto="Comparando…" />
      } @else {
        @for (l of listas(); track l.titulo) {
          <h3>{{ l.titulo }}</h3>
          <ul>
            @for (m of l.mensagens; track m.exemploId) {
              <li>
                {{ m.processo }}: <span class="log">{{ m.mensagem }}</span>
                <span class="discreto"> ({{ quantidade(m.eventos, 'evento', 'eventos') }})</span>
              </li>
            }
          </ul>
          @if (l.total > l.mensagens.length) {
            <p class="discreto">
              E mais {{ numero(l.total - l.mensagens.length) }} mensagens diferentes.
            </p>
          }
        } @empty {
          <p>Os não reconhecidos são os mesmos.</p>
        }
      }
    </section>
  `,
  styles: `
    section {
      margin-bottom: 1rem;
      padding: 0.75rem 1rem;
      border: 1px solid var(--p-content-border-color);
      border-radius: var(--p-content-border-radius);
    }
    .topo {
      margin: 0;
    }
    h2 {
      margin: 0;
    }
    h3 {
      margin: 0.75rem 0 0.25rem;
      font-size: 1rem;
    }
    ul {
      max-height: 12rem;
      margin: 0;
      padding-left: 1.25rem;
      overflow: auto;
    }
  `,
})
export class Comparacao {
  private readonly api = inject(Api);

  readonly analiseId = input.required<string>();
  /** Id da análise anterior. */
  readonly com = input.required<string>();
  readonly fechar = output();

  protected readonly numero = numero;
  protected readonly quantidade = quantidade;

  protected readonly comparacao = rxResource({
    params: () => ({ id: this.analiseId(), com: this.com() }),
    stream: ({ params }) => this.api.invoke(compararAnalises, params),
  });
  protected readonly listas = computed(() => {
    if (!this.comparacao.hasValue()) {
      return [];
    }
    const { sairam, totalSairam, entraram, totalEntraram } = this.comparacao.value();
    return [
      { titulo: 'Deixaram de ser não reconhecidas', mensagens: sairam, total: totalSairam },
      { titulo: 'Passaram a não ser reconhecidas', mensagens: entraram, total: totalEntraram },
    ].filter((l) => l.total > 0);
  });
}
