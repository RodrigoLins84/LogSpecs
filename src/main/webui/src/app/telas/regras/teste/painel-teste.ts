import { Component, computed, model, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Button } from 'primeng/button';
import { Textarea } from 'primeng/textarea';

import { LinhasOriginais } from '../../../api/models';
import { quantidade } from '../../../compartilhado/formatos';
import { TrazerLinhas } from './trazer-linhas';

/** Limite de `POST /regras/testar`. */
export const MAXIMO_DE_LINHAS = 500;

/** Linhas de log para testar as regras em edição. */
@Component({
  selector: 'app-painel-teste',
  imports: [Button, FormsModule, Textarea, TrazerLinhas],
  templateUrl: './painel-teste.html',
  styleUrl: './painel-teste.css',
})
export class PainelTeste {
  /** As linhas, uma por linha. Ficam com a tela, para não sumirem ao trocar de aba. */
  readonly texto = model.required<string>();

  protected readonly trazendo = signal(false);
  protected readonly origem = signal<string | undefined>(undefined);
  protected readonly linhas = computed(() => {
    const texto = this.texto().replace(/\n+$/, '');
    return texto ? texto.split('\n') : [];
  });
  protected readonly demais = computed(() => this.linhas().length > MAXIMO_DE_LINHAS);
  protected readonly contagem = computed(() => quantidade(this.linhas().length, 'linha', 'linhas'));

  protected editar(texto: string): void {
    this.origem.set(undefined);
    this.texto.set(texto);
  }

  protected receber({ linhas, eventos, total }: LinhasOriginais): void {
    this.trazendo.set(false);
    this.texto.set(linhas.join('\n'));
    this.origem.set(
      eventos < total
        ? `Vieram os primeiros ${eventos} de ${total} eventos.`
        : `${quantidade(total, 'evento trazido', 'eventos trazidos')} da análise.`,
    );
  }
}
