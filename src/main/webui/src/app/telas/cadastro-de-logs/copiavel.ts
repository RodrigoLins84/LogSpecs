import { Component, input, signal } from '@angular/core';
import { Button } from 'primeng/button';

/** Texto para copiar. Se o navegador não deixar, dá para selecionar à mão. */
@Component({
  selector: 'app-copiavel',
  imports: [Button],
  template: `
    <div class="topo-do-texto">
      <span>{{ rotulo() }}</span>
      <p-button
        [label]="situacao()"
        icon="pi pi-copy"
        size="small"
        severity="secondary"
        [text]="true"
        [ariaLabel]="situacao() + ': ' + rotulo()"
        (onClick)="copiar()"
      />
    </div>
    <pre class="log" tabindex="0" role="group" [attr.aria-label]="rotulo()">{{ texto() }}</pre>
  `,
  styles: `
    .topo-do-texto {
      display: flex;
      align-items: center;
      justify-content: space-between;
    }
    pre {
      margin: 0;
      padding: 0.6rem 0.75rem;
      border: 1px solid var(--p-content-border-color);
      border-radius: var(--p-content-border-radius);
      white-space: pre-wrap;
    }
  `,
})
export class Copiavel {
  readonly rotulo = input.required<string>();
  readonly texto = input.required<string>();
  protected readonly situacao = signal('Copiar');

  protected async copiar(): Promise<void> {
    try {
      await navigator.clipboard.writeText(this.texto());
      this.situacao.set('Copiado');
    } catch {
      this.situacao.set('Selecione e copie à mão');
    }
  }
}
