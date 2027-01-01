import { Component, computed, input, output } from '@angular/core';
import { Button } from 'primeng/button';
import { Message } from 'primeng/message';

import { RegraSugerida } from '../../api/models';
import { quantidade } from '../../compartilhado/formatos';

/** De onde veio a regra aberta e o que conferir nela. O texto do modelo entra sempre como texto, nunca como HTML. */
@Component({
  selector: 'app-aviso-sugestao',
  imports: [Button, Message],
  template: `
    @let s = sugestao();
    <p-message [severity]="s.valida ? 'info' : 'warn'">
      <section aria-label="Regra sugerida">
        <div class="titulo">
          <strong>
            {{ s.valida ? 'Regra sugerida, ainda não salva' : 'Sugestão com erros, não salva' }}
          </strong>
          <p-button label="Fechar aviso" size="small" [text]="true" (onClick)="fechar.emit()" />
        </div>
        @if (s.explicacao) {
          <p class="texto">{{ s.explicacao }}</p>
        }
        @if (s.erros.length) {
          <p>Ao chegar, ela tinha estes erros. Corrija nos blocos:</p>
          <ul>
            @for (e of s.erros; track $index) {
              <li>{{ e }}</li>
            }
          </ul>
        }
        @for (a of s.avisos; track $index) {
          <p>Aviso: {{ a }}.</p>
        }
        @if (s.valida) {
          <p>{{ alcance() }}</p>
        }
        @if (s.agrupamento) {
          <p>Um agrupamento novo veio junto, na aba Agrupamentos.</p>
        }
        <p>Escrita por {{ s.modelo }}. Pode conter erros: confira antes de salvar.</p>
      </section>
    </p-message>
  `,
  styles: `
    .titulo {
      display: flex;
      align-items: center;
      gap: 1rem;
    }
    p,
    ul {
      margin: 0.25rem 0 0;
    }
    .texto {
      white-space: pre-wrap;
      overflow-wrap: anywhere;
    }
  `,
})
export class AvisoSugestao {
  readonly sugestao = input.required<RegraSugerida>();
  /** As linhas são de um log contínuo, e não de uma análise. */
  readonly doLog = input(false);
  readonly fechar = output();

  protected readonly alcance = computed(() => {
    const { outrasNaoReconhecidas: novas, outrasReconhecidas: antigas } = this.sugestao();
    const partes = [
      ...(novas ? [quantidade(novas, 'outro não reconhecido', 'outros não reconhecidos')] : []),
      ...(antigas
        ? [quantidade(antigas, 'que outra regra já reconhece', 'que outras regras já reconhecem')]
        : []),
    ];
    const [de, em] = this.doLog()
      ? ['do período do log', 'No período do log']
      : ['desta análise', 'Nesta análise'];
    return partes.length
      ? `Além do que você escolheu, ela casa com eventos ${de}: ${partes.join(' e ')}.`
      : `${em}, ela só casa com o que você escolheu.`;
  });
}
