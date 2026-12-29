import { Component, DestroyRef, inject, input, linkedSignal, output, signal } from '@angular/core';
import { rxResource, takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Button } from 'primeng/button';
import { Dialog } from 'primeng/dialog';
import { InputText } from 'primeng/inputtext';
import { Message } from 'primeng/message';
import { Select } from 'primeng/select';
import { Textarea } from 'primeng/textarea';

import { Api } from '../../api/api';
import { alterarTipoDeLog, criarTipoDeLog, listarConjuntos } from '../../api/functions';
import { TipoDeLog } from '../../api/models';
import { Campo, FalhaDoFormulario, falhaDoFormulario } from '../../compartilhado/campo';
import { Carregando, Erro } from '../../compartilhado/estado';

/** Janela que cria um tipo de log ou altera o que recebeu. */
@Component({
  selector: 'app-formulario-tipo',
  imports: [
    Button,
    Campo,
    Carregando,
    Dialog,
    Erro,
    FormsModule,
    InputText,
    Message,
    Select,
    Textarea,
  ],
  template: `
    <p-dialog
      [header]="tipo() ? 'Alterar tipo de log' : 'Novo tipo de log'"
      [visible]="true"
      (visibleChange)="fechar.emit()"
      [modal]="true"
      [draggable]="false"
      [style]="{ width: '36rem' }"
    >
      @if (conjuntos.error(); as erro) {
        <app-erro [erro]="erro" (tentar)="conjuntos.reload()" />
      } @else if (!conjuntos.hasValue()) {
        <app-carregando />
      } @else {
        <form class="formulario" (ngSubmit)="gravar()">
          <app-campo rotulo="Nome" para="nome" [falha]="falha()">
            <input
              pInputText
              id="nome"
              name="nome"
              autocomplete="off"
              maxlength="80"
              aria-describedby="ajuda-nome"
              [invalid]="falha()?.campo === 'nome'"
              [(ngModel)]="nome"
            />
          </app-campo>
          <app-campo rotulo="Descrição, opcional" para="descricao" [falha]="falha()">
            <textarea
              pTextarea
              id="descricao"
              name="descricao"
              rows="3"
              maxlength="500"
              aria-describedby="ajuda-descricao"
              [(ngModel)]="descricao"
            ></textarea>
          </app-campo>
          <app-campo
            rotulo="Conjunto de regras"
            para="conjuntoId"
            ajuda="Vale sempre a versão mais nova. Para criar um conjunto, use a tela Regras."
            [falha]="falha()"
          >
            <p-select
              inputId="conjuntoId"
              ariaLabelledBy="rotulo-conjuntoId"
              name="conjuntoId"
              [options]="conjuntos.value()"
              optionLabel="nome"
              optionValue="id"
              placeholder="Escolha um conjunto"
              appendTo="body"
              [(ngModel)]="conjuntoId"
            />
          </app-campo>
          @if (falha(); as f) {
            @if (!f.campo) {
              <p-message severity="error" [text]="f.mensagem" />
            }
          }
          <p-button type="submit" label="Salvar" icon="pi pi-save" [loading]="gravando()" />
        </form>
      }
    </p-dialog>
  `,
})
export class FormularioTipo {
  private readonly api = inject(Api);
  private readonly destruicao = inject(DestroyRef);

  /** Falta ao criar. */
  readonly tipo = input<TipoDeLog>();
  readonly gravado = output<TipoDeLog>();
  readonly fechar = output();

  protected readonly conjuntos = rxResource({ stream: () => this.api.invoke(listarConjuntos) });
  protected readonly nome = linkedSignal(() => this.tipo()?.nome ?? '');
  protected readonly descricao = linkedSignal(() => this.tipo()?.descricao ?? '');
  protected readonly conjuntoId = linkedSignal(() => this.tipo()?.conjunto.id);
  protected readonly gravando = signal(false);
  protected readonly falha = signal<FalhaDoFormulario | undefined>(undefined);

  protected gravar(): void {
    if (this.gravando()) {
      return;
    }
    const conjuntoId = this.conjuntoId();
    if (!conjuntoId) {
      this.falha.set({ campo: 'conjuntoId', mensagem: 'Escolha o conjunto de regras' });
      return;
    }
    const body = { nome: this.nome(), descricao: this.descricao(), conjuntoId };
    const id = this.tipo()?.id;
    this.gravando.set(true);
    this.falha.set(undefined);
    (id
      ? this.api.invoke(alterarTipoDeLog, { id, body })
      : this.api.invoke(criarTipoDeLog, { body })
    )
      .pipe(takeUntilDestroyed(this.destruicao))
      .subscribe({
        next: (tipo) => this.gravado.emit(tipo),
        error: (e: unknown) => {
          this.gravando.set(false);
          this.falha.set(falhaDoFormulario(e));
        },
      });
  }
}
