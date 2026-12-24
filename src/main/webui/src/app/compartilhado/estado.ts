import { Component, computed, input, output } from '@angular/core';
import { Button } from 'primeng/button';
import { Message } from 'primeng/message';
import { ProgressSpinner } from 'primeng/progressspinner';

import { mensagemDeErro } from './erros';

@Component({
  selector: 'app-carregando',
  imports: [ProgressSpinner],
  template: `
    <div class="estado" role="status">
      <p-progress-spinner strokeWidth="4" [style]="{ width: '2rem', height: '2rem' }" />
      <span>{{ texto() }}</span>
    </div>
  `,
})
export class Carregando {
  readonly texto = input('Carregando…');
}

@Component({
  selector: 'app-erro',
  imports: [Button, Message],
  template: `
    <p-message severity="error" icon="pi pi-times-circle">
      <span class="estado">
        {{ mensagem() }}
        <p-button
          label="Tentar de novo"
          icon="pi pi-refresh"
          size="small"
          (onClick)="tentar.emit()"
        />
      </span>
    </p-message>
  `,
})
export class Erro {
  readonly erro = input.required<unknown>();
  readonly tentar = output();
  protected readonly mensagem = computed(() => mensagemDeErro(this.erro()));
}
