import { Component, ElementRef, inject, signal, viewChild } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { ConfirmationService } from 'primeng/api';
import { Button } from 'primeng/button';
import { ConfirmDialog } from 'primeng/confirmdialog';
import { Message } from 'primeng/message';
import { TableModule } from 'primeng/table';

import { Api } from '../../api/api';
import { excluirTipoDeLog, listarTiposDeLog } from '../../api/functions';
import { TipoDeLog } from '../../api/models';
import { perguntar } from '../../compartilhado/confirmacao';
import { mensagemDeErro } from '../../compartilhado/erros';
import { Carregando, Erro } from '../../compartilhado/estado';
import { FormularioTipo } from './formulario-tipo';

@Component({
  selector: 'app-tipos-de-log',
  imports: [Button, Carregando, ConfirmDialog, Erro, FormularioTipo, Message, TableModule],
  providers: [ConfirmationService],
  templateUrl: './tipos-de-log.html',
})
export class TiposDeLog {
  private readonly api = inject(Api);
  private readonly confirmacao = inject(ConfirmationService);
  private readonly titulo = viewChild.required<ElementRef<HTMLElement>>('titulo');

  protected readonly tipos = rxResource({ stream: () => this.api.invoke(listarTiposDeLog) });
  /** A janela aberta. Sem `tipo`, é para criar. */
  protected readonly formulario = signal<{ tipo?: TipoDeLog } | undefined>(undefined);
  protected readonly aviso = signal<{ texto: string; erro: boolean } | undefined>(undefined);

  protected editar(tipo?: TipoDeLog): void {
    this.aviso.set(undefined);
    this.formulario.set({ tipo });
  }

  protected gravado(tipo: TipoDeLog): void {
    this.formulario.set(undefined);
    this.aviso.set({ texto: `Tipo ${tipo.nome} salvo.`, erro: false });
    this.tipos.reload();
  }

  protected excluir(tipo: TipoDeLog): void {
    this.confirmacao.confirm(
      perguntar(
        'Excluir tipo de log',
        `Excluir o tipo ${tipo.nome}? O conjunto de regras continua existindo.`,
        'Excluir',
        () => this.confirmarExclusao(tipo),
      ),
    );
  }

  private confirmarExclusao(tipo: TipoDeLog): void {
    this.aviso.set(undefined);
    this.api.invoke(excluirTipoDeLog, { id: tipo.id }).subscribe({
      next: () => this.terminarExclusao(`Tipo ${tipo.nome} excluído.`, false),
      error: (e: unknown) => this.terminarExclusao(mensagemDeErro(e), true),
    });
  }

  private terminarExclusao(texto: string, erro: boolean): void {
    this.aviso.set({ texto, erro });
    this.tipos.reload();
    // O botão que tinha o foco sai da tela com a linha.
    this.titulo().nativeElement.focus();
  }
}
