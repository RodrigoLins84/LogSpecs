import { Component, effect, inject } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { Router, RouterLink } from '@angular/router';

import { Api } from '../../api/api';
import { listarLogs } from '../../api/functions';
import { Carregando, Erro } from '../../compartilhado/estado';

/** Página inicial: abre o primeiro log que já recebeu linhas, na ordem da barra lateral. */
@Component({
  selector: 'app-inicio',
  imports: [Carregando, Erro, RouterLink],
  template: `
    <h1>Log</h1>
    @if (logs.error(); as erro) {
      <app-erro [erro]="erro" (tentar)="logs.reload()" />
    } @else if (logs.hasValue() && logs.value().length === 0) {
      <p>
        Nenhum log ainda. Cadastre um em <a routerLink="/cadastro-de-logs">Cadastro de logs</a> e
        instale o enviador na máquina, ou envie um arquivo em
        <a routerLink="/analises/nova">Nova análise</a>.
      </p>
    } @else {
      <app-carregando />
    }
  `,
})
export class Inicio {
  private readonly api = inject(Api);
  private readonly roteador = inject(Router);

  protected readonly logs = rxResource({ stream: () => this.api.invoke(listarLogs) });

  constructor() {
    effect(() => {
      const logs = this.logs.hasValue() ? this.logs.value() : [];
      const log = logs.find((l) => l.ultimoRecebimento) ?? logs[0];
      if (log) {
        // No lugar do endereço inicial, para o botão Voltar do navegador não cair aqui de novo.
        void this.roteador.navigate(['/logs', log.id], { replaceUrl: true });
      }
    });
  }
}
