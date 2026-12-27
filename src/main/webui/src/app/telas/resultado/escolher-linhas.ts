import { Component, computed, inject, input, linkedSignal, output, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Button } from 'primeng/button';
import { Checkbox } from 'primeng/checkbox';
import { Dialog } from 'primeng/dialog';
import { RadioButton } from 'primeng/radiobutton';

import { Api } from '../../api/api';
import { listarVizinhos } from '../../api/functions';
import { MensagemAgrupada, PedidoDeSugestaoDeRegra } from '../../api/models';
import { Carregando, Erro } from '../../compartilhado/estado';
import { horarioDoLog } from '../../compartilhado/formatos';
import { Nomes } from './nomes';

const MAXIMO_NO_GRUPO = 100;

/** Janela em que o usuário diz se as mensagens são do mesmo tipo ou linhas de um mesmo grupo, e quais são. */
@Component({
  selector: 'app-escolher-linhas',
  imports: [Button, Carregando, Checkbox, Dialog, Erro, FormsModule, RadioButton],
  template: `
    <p-dialog
      header="Sugerir regra"
      [visible]="true"
      (visibleChange)="fechar.emit()"
      [modal]="true"
      [draggable]="false"
      [style]="{ width: '70rem', maxWidth: '95vw' }"
    >
      <div class="opcao">
        <p-radiobutton name="modo" inputId="mesmo-tipo" value="tipo" [(ngModel)]="modo" />
        <label for="mesmo-tipo">
          Mensagens do mesmo tipo. A regra precisa casar com todas as marcadas.
        </label>
      </div>
      <div class="opcao">
        <p-radiobutton name="modo" inputId="mesmo-grupo" value="grupo" [(ngModel)]="modo" />
        <label for="mesmo-grupo">
          Linhas de um mesmo grupo, como um stack trace. A regra é feita para a primeira, e as
          outras se juntam a ela.
        </label>
      </div>

      @if (modo() === 'tipo') {
        <ul class="log" aria-label="Mensagens marcadas">
          @for (m of marcadas(); track m.exemploId) {
            <li>{{ m.processo }}: {{ m.mensagem }}</li>
          }
        </ul>
      } @else if (vizinhos.error(); as erro) {
        <app-erro [erro]="erro" (tentar)="vizinhos.reload()" />
      } @else if (vizinhos.hasValue()) {
        <p class="discreto">
          Linhas próximas com o mesmo host, processo e PID, na ordem do log. Escolha a primeira e
          marque as outras do grupo.
        </p>
        <div class="linhas" tabindex="0" role="region" aria-label="Linhas próximas">
          <table>
            <thead>
              <tr>
                <th scope="col">Primeira</th>
                <th scope="col">No grupo</th>
                <th scope="col">Horário</th>
                <th scope="col">Mensagem</th>
              </tr>
            </thead>
            <tbody>
              @for (v of vizinhos.value(); track v.id) {
                <tr>
                  <td>
                    <p-radiobutton
                      name="primeira"
                      [value]="v.id"
                      [ngModel]="primeira()"
                      (ngModelChange)="abrirCom($event)"
                      [ariaLabel]="'Primeira linha: ' + v.mensagem"
                    />
                  </td>
                  <td>
                    <p-checkbox
                      [binary]="true"
                      [ngModel]="noGrupo().has(v.id)"
                      (ngModelChange)="marcar(v.id, $event)"
                      [disabled]="v.id <= primeira()"
                      [ariaLabel]="'No grupo: ' + v.mensagem"
                    />
                  </td>
                  <td>{{ horarioDoLog(v.ocorridoEm) }}</td>
                  <td>
                    <span class="log mensagem">{{ v.mensagem }}</span>
                    @if (v.regra) {
                      <span class="discreto">Reconhecida por {{ nomes().regra(v.regra) }}</span>
                    }
                  </td>
                </tr>
              }
            </tbody>
          </table>
        </div>
      } @else {
        <app-carregando />
      }

      <ng-template #footer>
        @if (impedimento(); as i) {
          <span class="discreto" role="status">{{ i }}</span>
        }
        <p-button
          label="Pedir sugestão"
          icon="pi pi-sparkles"
          [disabled]="!!impedimento()"
          (onClick)="pedir()"
        />
      </ng-template>
    </p-dialog>
  `,
  styles: `
    .opcao {
      display: flex;
      align-items: center;
      gap: 0.5rem;
      margin-bottom: 0.5rem;
    }
    ul {
      max-height: 40vh;
      margin: 0.75rem 0 0;
      padding-inline-start: 1.5rem;
      overflow: auto;
    }
    .linhas {
      max-height: 45vh;
      overflow: auto;
      border: 1px solid var(--p-content-border-color);
      border-radius: var(--p-content-border-radius);
    }
    table {
      width: 100%;
      border-collapse: collapse;
    }
    th {
      position: sticky;
      top: 0;
      z-index: 1;
      background: var(--p-content-background);
    }
    th,
    td {
      padding: 0.3rem 0.6rem;
      text-align: start;
      vertical-align: top;
    }
    td:nth-child(3) {
      white-space: nowrap;
    }
    .mensagem {
      display: block;
      white-space: pre-wrap;
      tab-size: 4;
    }
  `,
})
export class EscolherLinhas {
  private readonly api = inject(Api);

  readonly analiseId = input.required<string>();
  readonly marcadas = input.required<readonly MensagemAgrupada[]>();
  readonly nomes = input.required<Nomes>();
  readonly escolhida = output<PedidoDeSugestaoDeRegra>();
  readonly fechar = output();

  protected readonly horarioDoLog = horarioDoLog;
  protected readonly modo = signal<'tipo' | 'grupo'>('tipo');

  /** Na ordem do log, a primeira das marcadas. */
  private readonly inicial = computed(() => Math.min(...this.marcadas().map((m) => m.exemploId)));
  protected readonly vizinhos = rxResource({
    params: () =>
      this.modo() === 'grupo' ? { id: this.analiseId(), eventoId: this.inicial() } : undefined,
    stream: ({ params }) => this.api.invoke(listarVizinhos, params),
  });
  protected readonly primeira = linkedSignal(() => this.inicial());
  /** Sem a primeira. Já vêm escolhidas as que o usuário marcou na lista de mensagens. */
  protected readonly noGrupo = linkedSignal<ReadonlySet<number>>(() => {
    const marcadas = new Set(this.marcadas().map((m) => m.exemploId));
    const proximas = this.vizinhos.hasValue() ? this.vizinhos.value() : [];
    return new Set(
      proximas.map((v) => v.id).filter((id) => marcadas.has(id) && id > this.inicial()),
    );
  });
  protected readonly impedimento = computed(() => {
    if (this.modo() === 'tipo') {
      return undefined;
    }
    const total = this.noGrupo().size + 1;
    if (total < 2) {
      return 'Marque ao menos uma linha depois da primeira.';
    }
    return total > MAXIMO_NO_GRUPO
      ? `São ${total} linhas, e o limite é ${MAXIMO_NO_GRUPO}.`
      : undefined;
  });

  protected abrirCom(id: number): void {
    this.primeira.set(id);
    // O que vem antes da primeira não pode ser do grupo.
    this.noGrupo.update((ids) => new Set([...ids].filter((i) => i > id)));
  }

  protected marcar(id: number, sim: boolean): void {
    this.noGrupo.update((ids) => new Set(sim ? [...ids, id] : [...ids].filter((i) => i !== id)));
  }

  protected pedir(): void {
    const analiseId = this.analiseId();
    this.escolhida.emit(
      this.modo() === 'tipo'
        ? { analiseId, eventos: this.marcadas().map((m) => m.exemploId) }
        : {
            analiseId,
            eventos: [this.primeira(), ...this.noGrupo()],
            primeira: this.primeira(),
          },
    );
  }
}
