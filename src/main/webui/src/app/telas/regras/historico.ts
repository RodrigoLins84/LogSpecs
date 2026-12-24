import { Component, computed, inject, input, output } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { Button } from 'primeng/button';
import { Dialog } from 'primeng/dialog';
import { TableModule } from 'primeng/table';

import { Api } from '../../api/api';
import { listarVersoes } from '../../api/functions';
import { Carregando, Erro } from '../../compartilhado/estado';
import { instante } from '../../compartilhado/formatos';

/** Janela com as versões de um conjunto. Busca a lista cada vez que é criada. */
@Component({
  selector: 'app-historico',
  imports: [Button, Carregando, Dialog, Erro, TableModule],
  template: `
    <p-dialog
      header="Histórico de versões"
      [visible]="true"
      (visibleChange)="fechar.emit()"
      [modal]="true"
      [draggable]="false"
      [style]="{ width: '46rem' }"
    >
      @if (versoes.error(); as erro) {
        <app-erro [erro]="erro" (tentar)="versoes.reload()" />
      } @else if (!versoes.hasValue()) {
        <app-carregando />
      } @else {
        <p-table [value]="linhas()" dataKey="numero" [paginator]="linhas().length > 10" [rows]="10">
          <ng-template #header>
            <tr>
              <th scope="col">Versão</th>
              <th scope="col">Salva em</th>
              <th scope="col">Comentário</th>
              <th scope="col"><span class="p-hidden-accessible">Ações</span></th>
            </tr>
          </ng-template>
          <ng-template #body let-v>
            <tr>
              <td>{{ v.numero }}</td>
              <td>{{ v.salva }}</td>
              <td>{{ v.comentario ?? '—' }}</td>
              <td>
                @if (v.numero === aberta()) {
                  <span class="discreto">Aberta</span>
                } @else {
                  <p-button
                    label="Abrir"
                    size="small"
                    severity="secondary"
                    [ariaLabel]="'Abrir a versão ' + v.numero"
                    (onClick)="abrir.emit(v.numero)"
                  />
                }
              </td>
            </tr>
          </ng-template>
        </p-table>
      }
    </p-dialog>
  `,
})
export class Historico {
  private readonly api = inject(Api);

  readonly conjuntoId = input.required<string>();
  /** Número da versão que está na tela. */
  readonly aberta = input.required<number>();
  readonly abrir = output<number>();
  readonly fechar = output();

  protected readonly versoes = rxResource({
    params: () => this.conjuntoId(),
    stream: ({ params }) => this.api.invoke(listarVersoes, { id: params }),
  });
  protected readonly linhas = computed(() =>
    (this.versoes.hasValue() ? this.versoes.value() : []).map((v) => ({
      ...v,
      salva: instante(v.criadoEm),
    })),
  );
}
