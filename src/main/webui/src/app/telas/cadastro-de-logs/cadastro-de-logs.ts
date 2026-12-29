import { Component, computed, ElementRef, inject, signal, viewChild } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { ConfirmationService } from 'primeng/api';
import { Button } from 'primeng/button';
import { ConfirmDialog } from 'primeng/confirmdialog';
import { Message } from 'primeng/message';
import { TableModule } from 'primeng/table';

import { Api } from '../../api/api';
import { excluirLog, listarLogs, trocarChaveDoLog } from '../../api/functions';
import { LogComChave, LogDeMaquina } from '../../api/models';
import { perguntar } from '../../compartilhado/confirmacao';
import { mensagemDeErro } from '../../compartilhado/erros';
import { Carregando, Erro } from '../../compartilhado/estado';
import { instante } from '../../compartilhado/formatos';
import { ChaveDoLog } from './chave-do-log';
import { FormularioLog } from './formulario-log';

@Component({
  selector: 'app-cadastro-de-logs',
  imports: [
    Button,
    Carregando,
    ChaveDoLog,
    ConfirmDialog,
    Erro,
    FormularioLog,
    Message,
    TableModule,
  ],
  providers: [ConfirmationService],
  templateUrl: './cadastro-de-logs.html',
})
export class CadastroDeLogs {
  private readonly api = inject(Api);
  private readonly confirmacao = inject(ConfirmationService);
  private readonly titulo = viewChild.required<ElementRef<HTMLElement>>('titulo');

  protected readonly logs = rxResource({ stream: () => this.api.invoke(listarLogs) });
  protected readonly linhas = computed(() =>
    (this.logs.hasValue() ? this.logs.value() : []).map((log) => ({
      log,
      rotulo: rotulo(log),
      recebido: log.ultimoRecebimento ? instante(log.ultimoRecebimento) : 'Nunca',
    })),
  );
  /** A janela aberta. Sem `log`, é para criar. */
  protected readonly formulario = signal<{ log?: LogDeMaquina } | undefined>(undefined);
  /** Só enquanto a janela da chave estiver aberta: depois, ela não existe em mais nenhum lugar. */
  protected readonly comChave = signal<LogComChave | undefined>(undefined);
  protected readonly aviso = signal<{ texto: string; erro: boolean } | undefined>(undefined);

  protected editar(log?: LogDeMaquina): void {
    this.aviso.set(undefined);
    this.formulario.set({ log });
  }

  protected gravado(log: LogDeMaquina, chave?: string): void {
    this.formulario.set(undefined);
    this.aviso.set({ texto: `Log ${rotulo(log)} salvo.`, erro: false });
    if (chave) {
      this.comChave.set({ log, chave });
    }
    this.logs.reload();
  }

  protected trocarChave(log: LogDeMaquina): void {
    this.confirmacao.confirm(
      perguntar(
        'Trocar a chave',
        `Trocar a chave de ${rotulo(log)}? A atual deixa de valer na hora, e a máquina só volta a ` +
          'enviar depois de receber a nova.',
        'Trocar',
        () => this.confirmarTroca(log),
      ),
    );
  }

  private confirmarTroca(log: LogDeMaquina): void {
    this.aviso.set(undefined);
    this.api.invoke(trocarChaveDoLog, { id: log.id }).subscribe({
      next: (novo) => this.comChave.set(novo),
      error: (e: unknown) => this.aviso.set({ texto: mensagemDeErro(e), erro: true }),
    });
  }

  protected excluir(log: LogDeMaquina): void {
    this.confirmacao.confirm(
      perguntar(
        'Excluir log',
        `Excluir ${rotulo(log)} e tudo o que a máquina enviou? Não dá para desfazer.`,
        'Excluir',
        () => this.confirmarExclusao(log),
      ),
    );
  }

  private confirmarExclusao(log: LogDeMaquina): void {
    this.aviso.set(undefined);
    this.api.invoke(excluirLog, { id: log.id }).subscribe({
      next: () => this.terminarExclusao(`Log ${rotulo(log)} excluído.`, false),
      error: (e: unknown) => this.terminarExclusao(mensagemDeErro(e), true),
    });
  }

  private terminarExclusao(texto: string, erro: boolean): void {
    this.aviso.set({ texto, erro });
    this.logs.reload();
    // O botão que tinha o foco sai da tela com a linha.
    this.titulo().nativeElement.focus();
  }
}

function rotulo(log: LogDeMaquina): string {
  return `${log.nome} (${log.maquina})`;
}
