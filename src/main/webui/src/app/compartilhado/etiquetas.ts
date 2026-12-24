import { Component, computed, input } from '@angular/core';
import { Tag } from 'primeng/tag';

import { Severidade, Situacao } from '../api/models';
import { numero } from './formatos';

type Cor = 'danger' | 'warn' | 'info' | 'success' | 'secondary' | 'contrast';

/** Da mais grave para a menos grave. */
export const SEVERIDADES: readonly { valor: Severidade; nome: string; cor: Cor; icone: string }[] =
  [
    { valor: 'CRITICO', nome: 'Crítico', cor: 'contrast', icone: 'pi pi-ban' },
    { valor: 'ERRO', nome: 'Erro', cor: 'danger', icone: 'pi pi-times-circle' },
    { valor: 'AVISO', nome: 'Aviso', cor: 'warn', icone: 'pi pi-exclamation-triangle' },
    { valor: 'INFO', nome: 'Informação', cor: 'info', icone: 'pi pi-info-circle' },
  ];

const SITUACOES: Record<Situacao, { nome: string; cor: Cor; icone: string }> = {
  NA_FILA: { nome: 'Na fila', cor: 'secondary', icone: 'pi pi-clock' },
  PROCESSANDO: { nome: 'Processando', cor: 'info', icone: 'pi pi-spin pi-spinner' },
  CONCLUIDA: { nome: 'Concluída', cor: 'success', icone: 'pi pi-check' },
  FALHOU: { nome: 'Falhou', cor: 'danger', icone: 'pi pi-times' },
};

export function pendente(situacao: Situacao): boolean {
  return situacao === 'NA_FILA' || situacao === 'PROCESSANDO';
}

@Component({
  selector: 'app-severidade',
  imports: [Tag],
  template: `<p-tag [value]="texto()" [severity]="dados().cor" [icon]="dados().icone" />`,
})
export class EtiquetaSeveridade {
  readonly severidade = input.required<Severidade>();
  /** Se vier, aparece depois do nome. */
  readonly quantidade = input<number>();
  protected readonly dados = computed(
    () => SEVERIDADES.find((s) => s.valor === this.severidade()) ?? SEVERIDADES[3],
  );
  protected readonly texto = computed(() => {
    const quantidade = this.quantidade();
    return quantidade === undefined
      ? this.dados().nome
      : `${this.dados().nome}: ${numero(quantidade)}`;
  });
}

@Component({
  selector: 'app-situacao',
  imports: [Tag],
  template: `<p-tag [value]="dados().nome" [severity]="dados().cor" [icon]="dados().icone" />`,
})
export class EtiquetaSituacao {
  readonly situacao = input.required<Situacao>();
  protected readonly dados = computed(() => SITUACOES[this.situacao()]);
}
