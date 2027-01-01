import { Component, computed, inject, input, linkedSignal, signal, viewChild } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { Button } from 'primeng/button';
import { TableLazyLoadEvent, TableModule } from 'primeng/table';

import { Api } from '../../api/api';
import { listarMensagensSemRegra, listarNaoReconhecidos } from '../../api/functions';
import { MensagemAgrupada, PaginaDeMensagens } from '../../api/models';
import { Carregando, Erro } from '../../compartilhado/estado';
import { EtiquetaSeveridade } from '../../compartilhado/etiquetas';
import { numero, periodoDoLog, quantidade } from '../../compartilhado/formatos';
import { Origem } from '../../compartilhado/origem';
import { DetalheDaLinha } from '../log/detalhe-da-linha';
import { DetalheEvento } from './detalhe-evento';
import { ExplicacaoDoModelo } from './explicacao';
import { Nomes } from './nomes';
import { SugerirRegra } from './sugerir-regra';

/** As mensagens de uma análise, ou de um período de um log contínuo, que nenhuma regra reconheceu. */
@Component({
  selector: 'app-nao-reconhecidos',
  imports: [
    Button,
    Carregando,
    DetalheDaLinha,
    DetalheEvento,
    Erro,
    EtiquetaSeveridade,
    ExplicacaoDoModelo,
    SugerirRegra,
    TableModule,
  ],
  template: `
    @if (pagina.error(); as erro) {
      <app-erro [erro]="erro" (tentar)="pagina.reload()" />
    } @else if (visivel()) {
      @let p = visivel()!;
      @if (p.total === 0) {
        <p>As regras reconheceram todos os eventos.</p>
      } @else {
        <p class="discreto">
          {{ quantidade(p.total, 'mensagem diferente', 'mensagens diferentes') }}, da mais frequente
          para a menos. Cada número foi trocado por <code>#</code>.
        </p>
        <app-explicacao
          [origem]="origem()"
          [eventos]="exemplos()"
          [selecao]="descricaoDaSelecao()"
        />
        <app-sugerir-regra [origem]="origem()" [marcadas]="marcadas()" [nomes]="nomes()" />
        <p-table
          [value]="p.itens"
          dataKey="exemploId"
          [(selection)]="marcadas"
          size="small"
          [lazy]="true"
          [lazyLoadOnInit]="false"
          [paginator]="p.total > 50"
          [first]="posicao().primeiro"
          [rows]="posicao().tamanho"
          [rowsPerPageOptions]="[50, 100, 200]"
          [totalRecords]="p.total"
          [loading]="pagina.isLoading()"
          (onLazyLoad)="paginar($event)"
        >
          <ng-template #header>
            <tr>
              <th scope="col"><span class="p-hidden-accessible">Marcar</span></th>
              <th scope="col">Ocorrências</th>
              <th scope="col">Severidade</th>
              <th scope="col">Processo</th>
              <th scope="col">Mensagem</th>
              <th scope="col">Período</th>
              <th scope="col"><span class="p-hidden-accessible">Ações</span></th>
            </tr>
          </ng-template>
          <ng-template #body let-m>
            <tr>
              <td>
                <p-tableCheckbox
                  [value]="m"
                  [ariaLabel]="'Marcar ' + m.processo + ': ' + m.mensagem"
                />
              </td>
              <td>{{ numero(m.ocorrencias) }}</td>
              <td><app-severidade [severidade]="m.severidade" /></td>
              <td>{{ m.processo }}</td>
              <td class="log">{{ m.mensagem }}</td>
              <td>{{ periodoDoLog(m.primeira, m.ultima) }}</td>
              <td>
                <p-button
                  label="Ver exemplo"
                  size="small"
                  [text]="true"
                  [ariaLabel]="'Ver exemplo de ' + m.processo + ': ' + m.mensagem"
                  (onClick)="detalhe().abrir(m.exemploId)"
                />
              </td>
            </tr>
          </ng-template>
        </p-table>
      }
    } @else {
      <app-carregando />
    }
    @let o = origem();
    @if ('logId' in o) {
      <app-detalhe-da-linha #detalhe [logId]="o.logId" />
    } @else {
      <app-detalhe-evento #detalhe [analiseId]="o.analiseId" [nomes]="nomes()" />
    }
  `,
})
export class NaoReconhecidos {
  private readonly api = inject(Api);
  readonly origem = input.required<Origem>();
  /** Só da análise: no log contínuo, os nomes já vêm do servidor. */
  readonly nomes = input(new Nomes());
  protected readonly detalhe = viewChild.required<DetalheEvento | DetalheDaLinha>('detalhe');

  protected readonly numero = numero;
  protected readonly quantidade = quantidade;
  protected readonly periodoDoLog = periodoDoLog;

  /** Continuam marcadas ao mudar de página. */
  protected readonly marcadas = signal<MensagemAgrupada[]>([]);
  protected readonly exemplos = computed(() => this.marcadas().map((m) => m.exemploId));
  protected readonly descricaoDaSelecao = computed(
    () =>
      quantidade(this.marcadas().length, 'mensagem marcada', 'mensagens marcadas') +
      '. O modelo recebe um exemplo de cada.',
  );

  protected readonly posicao = signal({ primeiro: 0, tamanho: 50 });
  protected readonly pagina = rxResource({
    params: () => ({
      origem: this.origem(),
      pagina: Math.floor(this.posicao().primeiro / this.posicao().tamanho),
      tamanho: this.posicao().tamanho,
    }),
    stream: ({ params: { origem, ...posicao } }) => {
      if ('logId' in origem) {
        const { logId: id, ...periodo } = origem;
        return this.api.invoke(listarMensagensSemRegra, { id, ...periodo, ...posicao });
      }
      return this.api.invoke(listarNaoReconhecidos, { id: origem.analiseId, ...posicao });
    },
  });
  protected readonly visivel = linkedSignal<
    PaginaDeMensagens | undefined,
    PaginaDeMensagens | undefined
  >({
    source: () => (this.pagina.hasValue() ? this.pagina.value() : undefined),
    computation: (nova, anterior) => nova ?? anterior?.value,
  });

  protected paginar(evento: TableLazyLoadEvent): void {
    const nova = { primeiro: evento.first ?? 0, tamanho: evento.rows ?? 50 };
    const atual = this.posicao();
    if (nova.primeiro !== atual.primeiro || nova.tamanho !== atual.tamanho) {
      this.posicao.set(nova);
    }
  }
}
