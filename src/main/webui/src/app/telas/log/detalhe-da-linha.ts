import { Component, inject, input, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { Dialog } from 'primeng/dialog';

import { Api } from '../../api/api';
import { obterLinhaDoLog } from '../../api/functions';
import { Carregando, Erro } from '../../compartilhado/estado';
import { EtiquetaSeveridade, EtiquetaSituacaoDaLinha } from '../../compartilhado/etiquetas';
import { campos, horarioDoLog, quantidade } from '../../compartilhado/formatos';

/** Uma linha inteira e o evento dela. O texto do log entra sempre como texto, nunca como HTML. */
@Component({
  selector: 'app-detalhe-da-linha',
  imports: [Carregando, Dialog, Erro, EtiquetaSeveridade, EtiquetaSituacaoDaLinha],
  template: `
    <p-dialog
      header="Detalhe da linha"
      [visible]="numero() !== undefined"
      (visibleChange)="fechar($event)"
      [modal]="true"
      [draggable]="false"
      [resizable]="false"
      [dismissableMask]="true"
      [style]="{ width: '70rem', maxWidth: '95vw' }"
      (onHide)="devolverFoco()"
    >
      @if (detalhe.error(); as erro) {
        <app-erro [erro]="erro" (tentar)="detalhe.reload()" />
      } @else if (detalhe.hasValue()) {
        @let d = detalhe.value();
        <dl>
          <dt>Situação</dt>
          <dd><app-situacao-da-linha [situacao]="d.linha.situacao" /></dd>
          <dt>Horário</dt>
          <dd>{{ horarioDoLog(d.linha.horario) }}</dd>
          @if (d.evento; as e) {
            <dt>Severidade</dt>
            <dd><app-severidade [severidade]="e.severidade" /></dd>
            <dt>Origem</dt>
            <dd>{{ e.host }}, {{ e.processo }}{{ e.pid ? '[' + e.pid + ']' : '' }}</dd>
            <dt>Regra</dt>
            <dd>{{ e.nomeDaRegra || 'Nenhuma' }} ({{ e.categoria }})</dd>
            <dt>Regras usadas</dt>
            <dd>{{ e.conjunto }}, versão {{ e.versao }}</dd>
            @if (campos(e.campos); as texto) {
              <dt>Campos</dt>
              <dd class="log">{{ texto }}</dd>
            }
            @if (e.repeticoes > 1) {
              <dt>Repetições</dt>
              <dd>{{ e.repeticoes }}</dd>
            }
          }
        </dl>
        <h2>Linha {{ d.linha.numero }}</h2>
        <div class="linhas log" tabindex="0" role="region" aria-label="Linha inteira">
          <div class="texto">{{ d.linha.texto }}</div>
        </div>
        @if (d.evento; as e) {
          @if (e.quantidadeDeLinhas > 1) {
            <h2>{{ quantidade(e.quantidadeDeLinhas, 'linha', 'linhas') }} do evento</h2>
            @if (e.linhas.length < e.quantidadeDeLinhas) {
              <p>Aparecem as primeiras {{ quantidade(e.linhas.length, 'linha', 'linhas') }}.</p>
            }
            <!-- Com foco, para rolar pelo teclado -->
            <div class="linhas log" tabindex="0" role="region" aria-label="Linhas do evento">
              @for (linha of e.linhas; track linha.numero) {
                <div class="linha" [class.aberta]="linha.numero === d.linha.numero">
                  <span class="numero">{{ linha.numero }}</span><span class="texto"
                    >{{ linha.texto }}{{ linha.cortada ? '…' : '' }}</span
                  >
                </div>
              }
            </div>
          }
        } @else if (d.linha.situacao === 'NAO_PROCESSADA') {
          <p>
            Ainda sem evento: a linha espera as regras, ou as próximas linhas do mesmo grupo. A
            última linha recebida pode esperar até cerca de 11 minutos.
          </p>
        } @else {
          <p>Sem evento: a linha veio antes do primeiro cabeçalho do log.</p>
        }
      } @else {
        <app-carregando />
      }
    </p-dialog>
  `,
  styles: `
    dl {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: 0.4rem 1rem;
      margin: 0;
    }
    dt {
      font-weight: 600;
    }
    dd {
      margin: 0;
    }
    .linhas {
      max-height: 40vh;
      overflow: auto;
      border: 1px solid var(--p-content-border-color);
      border-radius: var(--p-content-border-radius);
      padding: 0.5rem;
    }
    .linha {
      display: flex;
      gap: 1rem;
    }
    .aberta {
      font-weight: 600;
    }
    .numero {
      min-width: 4ch;
      text-align: right;
      color: var(--p-text-muted-color);
      user-select: none;
    }
    .texto {
      flex: 1;
      white-space: pre-wrap;
      tab-size: 4;
    }
  `,
})
export class DetalheDaLinha {
  private readonly api = inject(Api);
  readonly logId = input.required<string>();
  protected readonly numero = signal<number | undefined>(undefined);

  protected readonly horarioDoLog = horarioDoLog;
  protected readonly campos = campos;
  protected readonly quantidade = quantidade;

  protected readonly detalhe = rxResource({
    params: () => {
      const numero = this.numero();
      return numero === undefined ? undefined : { id: this.logId(), numero };
    },
    stream: ({ params }) => this.api.invoke(obterLinhaDoLog, params),
  });
  private botao?: HTMLElement;

  abrir(numero: number): void {
    this.botao = document.activeElement as HTMLElement;
    this.numero.set(numero);
  }

  protected fechar(visivel: boolean): void {
    if (!visivel) {
      this.numero.set(undefined);
    }
  }

  protected devolverFoco(): void {
    this.botao?.focus();
  }
}
