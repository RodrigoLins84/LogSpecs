import { Component, computed, input } from '@angular/core';

import { campoDoErro, mensagemDeErro } from './erros';

/** Falha ao gravar um cadastro, ligada ao campo com problema quando a API diz qual é. */
export interface FalhaDoFormulario {
  campo?: string;
  mensagem: string;
}

export function falhaDoFormulario(erro: unknown): FalhaDoFormulario {
  return { campo: campoDoErro(erro), mensagem: mensagemDeErro(erro) };
}

/**
 * Rótulo, campo, ajuda e erro. O campo em si vai dentro, com `aria-describedby` igual a `"ajuda-" + para`.
 * Um `p-select` precisa também de `ariaLabelledBy` igual a `"rotulo-" + para`.
 */
@Component({
  selector: 'app-campo',
  template: `
    <label [for]="para()" [id]="'rotulo-' + para()">{{ rotulo() }}</label>
    <ng-content />
    <span [id]="'ajuda-' + para()">
      @if (erro(); as e) {
        <span class="erro" role="alert">{{ e }}</span>
      } @else {
        <span class="discreto">{{ ajuda() }}</span>
      }
    </span>
  `,
  styles: `
    :host {
      display: flex;
      flex-direction: column;
      gap: 0.35rem;
    }
    .erro {
      color: light-dark(var(--p-red-600), var(--p-red-400));
    }
  `,
})
export class Campo {
  readonly rotulo = input.required<string>();
  /** O `id` do campo, igual ao nome dele na API. */
  readonly para = input.required<string>();
  readonly ajuda = input('');
  readonly falha = input<FalhaDoFormulario>();
  protected readonly erro = computed(() => {
    const falha = this.falha();
    return falha?.campo === this.para() ? falha.mensagem : undefined;
  });
}
