import {
  Component,
  computed,
  DestroyRef,
  inject,
  linkedSignal,
  output,
  signal,
} from '@angular/core';
import { rxResource, takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Button } from 'primeng/button';
import { Checkbox } from 'primeng/checkbox';
import { Dialog } from 'primeng/dialog';
import { InputText } from 'primeng/inputtext';
import { Message } from 'primeng/message';
import { Select } from 'primeng/select';

import { Api } from '../../../api/api';
import { listarAnalises, obterLinhas } from '../../../api/functions';
import { LinhasOriginais } from '../../../api/models';
import { mensagemDeErro } from '../../../compartilhado/erros';
import { Carregando, Erro } from '../../../compartilhado/estado';
import { opcoesDeAnalise } from './analises';

/** Janela que busca linhas originais de uma análise. */
@Component({
  selector: 'app-trazer-linhas',
  imports: [Button, Carregando, Checkbox, Dialog, Erro, FormsModule, InputText, Message, Select],
  template: `
    <p-dialog
      header="Trazer linhas de uma análise"
      [visible]="true"
      (visibleChange)="fechar.emit()"
      [modal]="true"
      [draggable]="false"
      [style]="{ width: '40rem' }"
    >
      @if (analises.error(); as erro) {
        <app-erro [erro]="erro" (tentar)="analises.reload()" />
      } @else if (!analises.hasValue()) {
        <app-carregando />
      } @else if (opcoes().length === 0) {
        <p>Nenhuma análise concluída ainda.</p>
      } @else {
        <form (ngSubmit)="trazer()">
          <p-select
            name="analise"
            [options]="opcoes()"
            optionLabel="nome"
            optionValue="id"
            [(ngModel)]="analise"
            ariaLabel="Análise"
            appendTo="body"
          />
          <input
            pInputText
            name="texto"
            [(ngModel)]="texto"
            placeholder="Só eventos com este texto, opcional"
            aria-label="Texto a procurar"
          />
          <span class="opcao">
            <p-checkbox
              name="naoReconhecidos"
              inputId="so-nao-reconhecidos"
              [binary]="true"
              [(ngModel)]="naoReconhecidos"
            />
            <label for="so-nao-reconhecidos">Só os que nenhuma regra reconheceu</label>
          </span>
          <p class="discreto">Vêm até 500 linhas. As que estão no painel são substituídas.</p>
          @if (aviso(); as a) {
            <p-message [severity]="a.erro ? 'error' : 'info'" [text]="a.texto" />
          }
          <p-button type="submit" label="Trazer linhas" [loading]="buscando()" />
        </form>
      }
    </p-dialog>
  `,
  styles: `
    form {
      display: flex;
      flex-direction: column;
      align-items: stretch;
      gap: 0.75rem;
    }
    p {
      margin: 0;
    }
    .opcao {
      display: flex;
      align-items: center;
      gap: 0.5rem;
    }
  `,
})
export class TrazerLinhas {
  private readonly api = inject(Api);
  private readonly destruicao = inject(DestroyRef);

  readonly trazidas = output<LinhasOriginais>();
  readonly fechar = output();

  protected readonly analises = rxResource({ stream: () => this.api.invoke(listarAnalises) });
  protected readonly opcoes = computed(() =>
    opcoesDeAnalise(this.analises.hasValue() ? this.analises.value() : []),
  );
  protected readonly analise = linkedSignal(() => this.opcoes()[0]?.id);
  protected readonly texto = signal('');
  protected readonly naoReconhecidos = signal(true);
  protected readonly buscando = signal(false);
  protected readonly aviso = signal<{ texto: string; erro: boolean } | undefined>(undefined);

  protected trazer(): void {
    const id = this.analise();
    if (!id || this.buscando()) {
      return;
    }
    this.buscando.set(true);
    this.aviso.set(undefined);
    this.api
      .invoke(obterLinhas, {
        id,
        naoReconhecidos: this.naoReconhecidos(),
        ...(this.texto() ? { texto: this.texto() } : {}),
      })
      .pipe(takeUntilDestroyed(this.destruicao))
      .subscribe({
        next: (linhas) => {
          this.buscando.set(false);
          if (linhas.linhas.length) {
            this.trazidas.emit(linhas);
          } else {
            this.aviso.set({ texto: 'Nenhum evento com esses filtros.', erro: false });
          }
        },
        error: (e: unknown) => {
          this.buscando.set(false);
          this.aviso.set({ texto: mensagemDeErro(e), erro: true });
        },
      });
  }
}
