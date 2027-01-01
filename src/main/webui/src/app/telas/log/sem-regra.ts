import { Component, computed, inject, input } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';

import { Api } from '../../api/api';
import { obterLog } from '../../api/functions';
import { Carregando, Erro } from '../../compartilhado/estado';
import { periodoDoLog } from '../../compartilhado/formatos';
import { NaoReconhecidos } from '../resultado/nao-reconhecidos';
import { diaDe, normalizar, paraConsulta, Periodo } from './periodo';

/** Cria regras, com a ajuda do modelo, para as linhas de um período do log que nenhuma regra reconheceu. */
@Component({
  selector: 'app-sem-regra',
  imports: [Carregando, Erro, NaoReconhecidos, RouterLink],
  template: `
    <h1>Linhas sem regra</h1>
    @if (log.error(); as erro) {
      <app-erro [erro]="erro" (tentar)="log.reload()" />
    } @else if (!log.hasValue()) {
      <app-carregando />
    } @else {
      @let l = log.value().log;
      <p class="discreto">
        <strong>{{ l.nome }}</strong> · {{ l.maquina }} · {{ l.caminho }} · {{ l.tipo.nome }}
      </p>
      @if (periodo(); as p) {
        <p>
          {{ periodoDoLog(p.de, p.ate) }} ·
          <a [routerLink]="['/logs', id()]" [queryParams]="p">Voltar ao log ou mudar o período</a>
        </p>
        <p>
          Marque mensagens do mesmo tipo e use <strong>Sugerir regra</strong>. A regra abre no
          editor, com as linhas no teste. Depois de salvar, reprocesse o período para ela valer
          também para as linhas já recebidas.
        </p>
      }
      @if (origem(); as o) {
        <app-nao-reconhecidos [origem]="o" />
      } @else {
        <p>A máquina ainda não enviou nenhuma linha.</p>
      }
    }
  `,
})
export class SemRegra {
  private readonly api = inject(Api);

  /** Do endereço. */
  readonly id = input.required<string>();
  readonly de = input<string>();
  readonly ate = input<string>();

  protected readonly periodoDoLog = periodoDoLog;
  protected readonly log = rxResource({
    params: () => this.id(),
    stream: ({ params }) => this.api.invoke(obterLog, { id: params }),
  });
  /** Sem período no endereço, o último dia que tem linhas, como na tela do log. */
  protected readonly periodo = computed<Periodo | undefined>(() => {
    const [de, ate] = [normalizar(this.de()), normalizar(this.ate())];
    if (de && ate && de <= ate) {
      return { de, ate };
    }
    const guardado = this.log.hasValue() ? this.log.value().periodo : undefined;
    return guardado && diaDe(guardado.fim);
  });
  protected readonly origem = computed(() => {
    const periodo = this.periodo();
    return periodo && { logId: this.id(), ...paraConsulta(periodo) };
  });
}
