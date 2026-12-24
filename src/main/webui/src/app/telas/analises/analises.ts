import { Component, computed, ElementRef, inject, signal, viewChild } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { ConfirmationService } from 'primeng/api';
import { Button, ButtonDirective, ButtonIcon, ButtonLabel } from 'primeng/button';
import { ConfirmDialog } from 'primeng/confirmdialog';
import { Message } from 'primeng/message';
import { TableModule } from 'primeng/table';

import { Api } from '../../api/api';
import { excluirAnalise, listarAnalises } from '../../api/functions';
import { Analise } from '../../api/models';
import { mensagemDeErro } from '../../compartilhado/erros';
import { Carregando, Erro } from '../../compartilhado/estado';
import {
  EtiquetaSeveridade,
  EtiquetaSituacao,
  pendente,
  SEVERIDADES,
} from '../../compartilhado/etiquetas';
import { instante, periodoDoLog } from '../../compartilhado/formatos';
import { recarregarEnquanto } from '../../compartilhado/recarga';

@Component({
  selector: 'app-analises',
  imports: [
    Button,
    ButtonDirective,
    ButtonIcon,
    ButtonLabel,
    Carregando,
    ConfirmDialog,
    Erro,
    EtiquetaSeveridade,
    EtiquetaSituacao,
    Message,
    RouterLink,
    TableModule,
  ],
  providers: [ConfirmationService],
  templateUrl: './analises.html',
})
export class Analises {
  private readonly api = inject(Api);
  private readonly confirmacao = inject(ConfirmationService);
  private readonly titulo = viewChild.required<ElementRef<HTMLElement>>('titulo');

  protected readonly analises = rxResource({ stream: () => this.api.invoke(listarAnalises) });
  protected readonly excluindo = signal<string | undefined>(undefined);
  protected readonly aviso = signal<{ texto: string; erro: boolean } | undefined>(undefined);
  protected readonly linhas = computed(() =>
    (this.analises.hasValue() ? this.analises.value() : []).map((analise) => ({
      analise,
      nomes: nomes(analise),
      periodo:
        analise.inicioLog && analise.fimLog
          ? periodoDoLog(analise.inicioLog, analise.fimLog)
          : undefined,
      criada: instante(analise.criadaEm),
      severidades: SEVERIDADES.map(({ valor }) => ({
        valor,
        quantidade: analise.porSeveridade?.[valor] ?? 0,
      })).filter((s) => s.quantidade > 0),
    })),
  );

  constructor() {
    recarregarEnquanto(this.analises, () =>
      this.linhas().some(({ analise }) => pendente(analise.situacao)),
    );
  }

  protected excluir(analise: Analise): void {
    this.confirmacao.confirm({
      header: 'Excluir análise',
      message: `Excluir a análise de ${nomes(analise)} e o resultado dela? Não dá para desfazer.`,
      acceptLabel: 'Excluir',
      rejectLabel: 'Cancelar',
      acceptButtonProps: { severity: 'danger' },
      rejectButtonProps: { severity: 'secondary', outlined: true },
      defaultFocus: 'reject',
      accept: () => this.confirmarExclusao(analise),
    });
  }

  private confirmarExclusao(analise: Analise): void {
    this.excluindo.set(analise.id);
    this.aviso.set(undefined);
    this.api.invoke(excluirAnalise, { id: analise.id }).subscribe({
      next: () => this.terminarExclusao(`Análise de ${nomes(analise)} excluída.`, false),
      error: (e: unknown) => this.terminarExclusao(mensagemDeErro(e), true),
    });
  }

  private terminarExclusao(texto: string, erro: boolean): void {
    this.excluindo.set(undefined);
    this.aviso.set({ texto, erro });
    this.analises.reload();
    // O botão que tinha o foco sai da tela com a linha.
    this.titulo().nativeElement.focus();
  }
}

function nomes(analise: Analise): string {
  return analise.arquivos.map((a) => a.nome).join(', ');
}
