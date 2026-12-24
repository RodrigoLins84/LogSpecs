import {
  Component,
  computed,
  DestroyRef,
  inject,
  input,
  linkedSignal,
  output,
  signal,
} from '@angular/core';
import { rxResource, takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Button } from 'primeng/button';
import { Dialog } from 'primeng/dialog';
import { Message } from 'primeng/message';
import { Select } from 'primeng/select';

import { Api } from '../../api/api';
import { listarVersoes, reprocessarAnalise } from '../../api/functions';
import { Analise } from '../../api/models';
import { mensagemDeErro } from '../../compartilhado/erros';
import { Carregando, Erro } from '../../compartilhado/estado';
import { instante } from '../../compartilhado/formatos';

/** Janela que analisa os mesmos arquivos com outra versão das regras. */
@Component({
  selector: 'app-reprocessar',
  imports: [Button, Carregando, Dialog, Erro, FormsModule, Message, Select],
  template: `
    <p-dialog
      header="Reprocessar"
      [visible]="true"
      (visibleChange)="fechar.emit()"
      [modal]="true"
      [draggable]="false"
      [style]="{ width: '36rem' }"
    >
      @if (versoes.error(); as erro) {
        <app-erro [erro]="erro" (tentar)="versoes.reload()" />
      } @else if (!versoes.hasValue()) {
        <app-carregando />
      } @else {
        <form (ngSubmit)="reprocessar()">
          <p>
            Cria uma análise nova dos mesmos arquivos e compara os não reconhecidos. Esta continua
            como está.
          </p>
          <label for="versao-das-regras"
            >Versão das regras de {{ analise().regras.conjunto }}</label
          >
          <p-select
            name="versao"
            inputId="versao-das-regras"
            [options]="opcoes()"
            optionLabel="nome"
            optionValue="id"
            [(ngModel)]="versao"
            appendTo="body"
          />
          @if (versao() === analise().regras.id) {
            <p class="discreto">É a mesma versão desta análise: o resultado será igual.</p>
          }
          @if (falha(); as f) {
            <p-message severity="error" [text]="f" />
          }
          <p-button type="submit" label="Reprocessar agora" [loading]="enviando()" />
        </form>
      }
    </p-dialog>
  `,
  styles: `
    form {
      display: flex;
      flex-direction: column;
      gap: 0.75rem;
    }
    p {
      margin: 0;
    }
  `,
})
export class Reprocessar {
  private readonly api = inject(Api);
  private readonly destruicao = inject(DestroyRef);

  readonly analise = input.required<Analise>();
  /** O id da análise nova, que está na fila. */
  readonly criada = output<string>();
  readonly fechar = output();

  protected readonly versoes = rxResource({
    params: () => this.analise().regras.conjuntoId,
    stream: ({ params: id }) => this.api.invoke(listarVersoes, { id }),
  });
  /** Da mais nova para a mais antiga. */
  protected readonly opcoes = computed(() =>
    (this.versoes.hasValue() ? this.versoes.value() : []).map((v) => ({
      id: v.id,
      nome: `Versão ${v.numero}, de ${instante(v.criadoEm)}${v.comentario ? ': ' + v.comentario : ''}`,
    })),
  );
  protected readonly versao = linkedSignal(() => this.opcoes()[0]?.id);
  protected readonly enviando = signal(false);
  protected readonly falha = signal<string | undefined>(undefined);

  protected reprocessar(): void {
    const versaoRegrasId = this.versao();
    if (!versaoRegrasId || this.enviando()) {
      return;
    }
    this.enviando.set(true);
    this.falha.set(undefined);
    this.api
      .invoke(reprocessarAnalise, { id: this.analise().id, body: { versaoRegrasId } })
      .pipe(takeUntilDestroyed(this.destruicao))
      .subscribe({
        next: ({ id }) => this.criada.emit(id),
        error: (e: unknown) => {
          this.enviando.set(false);
          this.falha.set(mensagemDeErro(e));
        },
      });
  }
}
