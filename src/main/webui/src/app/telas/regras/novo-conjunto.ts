import { Component, computed, DestroyRef, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Button } from 'primeng/button';
import { Dialog } from 'primeng/dialog';
import { InputText } from 'primeng/inputtext';
import { Message } from 'primeng/message';
import { Select } from 'primeng/select';
import { map, Observable, of, switchMap } from 'rxjs';

import { Api } from '../../api/api';
import { criarConjunto, listarVersoes, obterVersao } from '../../api/functions';
import { Conjunto, NovoConjunto as Pedido } from '../../api/models';
import { mensagemDeErro } from '../../compartilhado/erros';
import { ConjuntoRegras } from './modelo';

const VAZIO = '';

/** Janela que cria um conjunto de regras, vazio ou a partir da versão mais nova de outro. */
@Component({
  selector: 'app-novo-conjunto',
  imports: [Button, Dialog, FormsModule, InputText, Message, Select],
  template: `
    <p-dialog
      header="Novo conjunto de regras"
      [visible]="true"
      (visibleChange)="fechar.emit()"
      [modal]="true"
      [draggable]="false"
      [style]="{ width: '32rem' }"
    >
      <form class="formulario" (ngSubmit)="criar()">
        <label for="nome-do-conjunto">Nome</label>
        <input
          pInputText
          id="nome-do-conjunto"
          name="nome"
          autocomplete="off"
          maxlength="80"
          [(ngModel)]="nome"
        />
        <label for="origem-do-conjunto" id="rotulo-origem">Começar com</label>
        <p-select
          inputId="origem-do-conjunto"
          ariaLabelledBy="rotulo-origem"
          name="origem"
          [options]="origens()"
          optionLabel="nome"
          optionValue="id"
          appendTo="body"
          [(ngModel)]="origem"
        />
        <p class="discreto">
          A cópia usa a última versão salva. Depois disso, os dois conjuntos são independentes.
        </p>
        @if (falha(); as f) {
          <p-message severity="error" [text]="f" />
        }
        <p-button
          type="submit"
          label="Criar"
          icon="pi pi-plus"
          [disabled]="!nome().trim()"
          [loading]="criando()"
        />
      </form>
    </p-dialog>
  `,
  styles: `
    p {
      margin: 0;
    }
    .formulario {
      gap: 0.6rem;
    }
  `,
})
export class NovoConjunto {
  private readonly api = inject(Api);
  private readonly destruicao = inject(DestroyRef);

  readonly conjuntos = input.required<readonly Conjunto[]>();
  readonly criado = output<Conjunto>();
  readonly fechar = output();

  protected readonly origens = computed(() => [
    { id: VAZIO, nome: 'Nenhuma regra' },
    ...this.conjuntos().map(({ id, nome }) => ({ id, nome: `Cópia de ${nome}` })),
  ]);
  protected readonly nome = signal('');
  protected readonly origem = signal(VAZIO);
  protected readonly criando = signal(false);
  protected readonly falha = signal<string | undefined>(undefined);

  protected criar(): void {
    const nome = this.nome().trim();
    if (!nome || this.criando()) {
      return;
    }
    this.criando.set(true);
    this.falha.set(undefined);
    this.conteudo(nome, this.origem())
      .pipe(
        switchMap((body) => this.api.invoke(criarConjunto, { body })),
        takeUntilDestroyed(this.destruicao),
      )
      .subscribe({
        next: ({ id, conjuntoId, numero, criadoEm }) =>
          this.criado.emit({
            id: conjuntoId,
            nome,
            criadoEm,
            versaoAtual: { id, numero, criadoEm },
          }),
        error: (e: unknown) => {
          this.criando.set(false);
          this.falha.set(mensagemDeErro(e));
        },
      });
  }

  private conteudo(nome: string, id: string): Observable<Pedido> {
    if (id === VAZIO) {
      const regras: ConjuntoRegras = { versao: '1.0', nome, regras: [] };
      return of({ regras });
    }
    // O número vem do servidor: a lista desta tela pode ser anterior à última gravação.
    return this.api.invoke(listarVersoes, { id }).pipe(
      switchMap(([atual]) => this.api.invoke(obterVersao, { id, numero: atual.numero })),
      map(({ numero, regras, layout }) => {
        const original = regras as ConjuntoRegras;
        return {
          regras: { ...original, nome },
          ...(layout ? { layout: layout as unknown } : {}),
          comentario: `Copiado de ${original.nome}, versão ${numero}`,
        };
      }),
    );
  }
}
