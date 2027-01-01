import { Component, computed, input } from '@angular/core';
import { Tag } from 'primeng/tag';

import {
  ContagemDeLinhas,
  ContagemPorSeveridade,
  Severidade,
  Situacao,
  SituacaoDaLinha,
} from '../api/models';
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

/** Legenda do log contínuo: sempre com cor, ícone e texto. */
export const SITUACOES_DA_LINHA: readonly {
  valor: SituacaoDaLinha;
  nome: string;
  curto: string;
  cor: Cor;
  icone: string;
}[] = [
  {
    valor: 'NAO_PROCESSADA',
    nome: 'Não processada',
    curto: 'Não processada',
    cor: 'secondary',
    icone: 'pi pi-clock',
  },
  {
    valor: 'PROCESSADA',
    nome: 'Processada',
    curto: 'Processada',
    cor: 'success',
    icone: 'pi pi-check',
  },
  {
    valor: 'SEM_REGRA',
    nome: 'Processada, sem regra compatível',
    curto: 'Sem regra',
    cor: 'warn',
    icone: 'pi pi-question-circle',
  },
];

/** Com `quantidade`, é um item da legenda, com o nome inteiro. Sem ela, é a marca de uma linha. */
@Component({
  selector: 'app-situacao-da-linha',
  imports: [Tag],
  template: `<p-tag [value]="texto()" [severity]="dados().cor" [icon]="dados().icone" />`,
})
export class EtiquetaSituacaoDaLinha {
  readonly situacao = input.required<SituacaoDaLinha>();
  readonly quantidade = input<number>();
  protected readonly dados = computed(
    () => SITUACOES_DA_LINHA.find((s) => s.valor === this.situacao()) ?? SITUACOES_DA_LINHA[0],
  );
  protected readonly texto = computed(() => {
    const quantidade = this.quantidade();
    return quantidade === undefined
      ? this.dados().curto
      : `${this.dados().nome}: ${numero(quantidade)}`;
  });
}

export function quantidadeNaSeveridade(
  contagem: ContagemPorSeveridade,
  severidade: Severidade,
): number {
  switch (severidade) {
    case 'CRITICO':
      return contagem.critico;
    case 'ERRO':
      return contagem.erro;
    case 'AVISO':
      return contagem.aviso;
    case 'INFO':
      return contagem.info;
  }
}

export function quantidadeNaSituacao(
  contagem: ContagemDeLinhas,
  situacao: SituacaoDaLinha,
): number {
  switch (situacao) {
    case 'NAO_PROCESSADA':
      return contagem.naoProcessadas;
    case 'PROCESSADA':
      return contagem.processadas;
    case 'SEM_REGRA':
      return contagem.semRegra;
  }
}
