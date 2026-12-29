import { Component, DestroyRef, inject, input, linkedSignal, output, signal } from '@angular/core';
import { rxResource, takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Button } from 'primeng/button';
import { Dialog } from 'primeng/dialog';
import { InputText } from 'primeng/inputtext';
import { Message } from 'primeng/message';
import { Select } from 'primeng/select';
import { map } from 'rxjs';

import { Api } from '../../api/api';
import { alterarLog, criarLog, listarTiposDeLog } from '../../api/functions';
import { LogComChave, LogDeMaquina } from '../../api/models';
import { Campo, FalhaDoFormulario, falhaDoFormulario } from '../../compartilhado/campo';
import { Carregando, Erro } from '../../compartilhado/estado';

/** Janela que cadastra um log ou altera o que recebeu. Ao criar, a resposta traz a chave. */
@Component({
  selector: 'app-formulario-log',
  imports: [
    Button,
    Campo,
    Carregando,
    Dialog,
    Erro,
    FormsModule,
    InputText,
    Message,
    RouterLink,
    Select,
  ],
  template: `
    <p-dialog
      [header]="log() ? 'Alterar log' : 'Novo log'"
      [visible]="true"
      (visibleChange)="fechar.emit()"
      [modal]="true"
      [draggable]="false"
      [style]="{ width: '36rem' }"
    >
      @if (tipos.error(); as erro) {
        <app-erro [erro]="erro" (tentar)="tipos.reload()" />
      } @else if (!tipos.hasValue()) {
        <app-carregando />
      } @else if (tipos.value().length === 0) {
        <p>
          Antes, crie um tipo em <a routerLink="/tipos-de-log">Tipos de log</a>: é ele que diz que
          regras valem para o log.
        </p>
      } @else {
        <form class="formulario" (ngSubmit)="gravar()">
          <app-campo
            rotulo="Nome do log"
            para="nome"
            ajuda="Distingue máquinas com o mesmo nome, como syslog_atanasio. Sem espaços nem acentos."
            [falha]="falha()"
          >
            <input
              pInputText
              id="nome"
              name="nome"
              autocomplete="off"
              spellcheck="false"
              maxlength="80"
              aria-describedby="ajuda-nome"
              [invalid]="falha()?.campo === 'nome'"
              [(ngModel)]="nome"
            />
          </app-campo>
          <app-campo
            rotulo="Máquina"
            para="maquina"
            ajuda="Pode se repetir em outros logs, como orangepi."
            [falha]="falha()"
          >
            <input
              pInputText
              id="maquina"
              name="maquina"
              autocomplete="off"
              spellcheck="false"
              maxlength="253"
              aria-describedby="ajuda-maquina"
              [invalid]="falha()?.campo === 'maquina'"
              [(ngModel)]="maquina"
            />
          </app-campo>
          <app-campo rotulo="Arquivo na máquina" para="caminho" [falha]="falha()">
            <input
              pInputText
              id="caminho"
              name="caminho"
              autocomplete="off"
              spellcheck="false"
              maxlength="500"
              aria-describedby="ajuda-caminho"
              [invalid]="falha()?.campo === 'caminho'"
              [(ngModel)]="caminho"
            />
          </app-campo>
          <app-campo rotulo="Tipo de log" para="tipoId" [falha]="falha()">
            <p-select
              inputId="tipoId"
              ariaLabelledBy="rotulo-tipoId"
              name="tipoId"
              [options]="tipos.value()"
              optionLabel="nome"
              optionValue="id"
              placeholder="Escolha um tipo"
              appendTo="body"
              [(ngModel)]="tipoId"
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
export class FormularioLog {
  private readonly api = inject(Api);
  private readonly destruicao = inject(DestroyRef);

  /** Falta ao criar. */
  readonly log = input<LogDeMaquina>();
  /** `chave` só vem ao criar. */
  readonly gravado = output<Omit<LogComChave, 'chave'> & Partial<LogComChave>>();
  readonly fechar = output();

  protected readonly tipos = rxResource({ stream: () => this.api.invoke(listarTiposDeLog) });
  protected readonly nome = linkedSignal(() => this.log()?.nome ?? '');
  protected readonly maquina = linkedSignal(() => this.log()?.maquina ?? '');
  protected readonly caminho = linkedSignal(() => this.log()?.caminho ?? '/var/log/syslog');
  protected readonly tipoId = linkedSignal(() => this.log()?.tipo.id);
  protected readonly gravando = signal(false);
  protected readonly falha = signal<FalhaDoFormulario | undefined>(undefined);

  protected gravar(): void {
    if (this.gravando()) {
      return;
    }
    const tipoId = this.tipoId();
    if (!tipoId) {
      this.falha.set({ campo: 'tipoId', mensagem: 'Escolha o tipo de log' });
      return;
    }
    const body = { nome: this.nome(), maquina: this.maquina(), caminho: this.caminho(), tipoId };
    const id = this.log()?.id;
    this.gravando.set(true);
    this.falha.set(undefined);
    (id
      ? this.api.invoke(alterarLog, { id, body }).pipe(map((log) => ({ log })))
      : this.api.invoke(criarLog, { body })
    )
      .pipe(takeUntilDestroyed(this.destruicao))
      .subscribe({
        next: (resposta) => this.gravado.emit(resposta),
        error: (e: unknown) => {
          this.gravando.set(false);
          this.falha.set(falhaDoFormulario(e));
        },
      });
  }
}
