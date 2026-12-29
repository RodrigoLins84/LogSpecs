import { Component, computed, inject } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { Button } from 'primeng/button';
import { TableModule } from 'primeng/table';

import { Api } from '../../api/api';
import { resumirLogs } from '../../api/functions';
import { Carregando, Erro } from '../../compartilhado/estado';
import {
  EtiquetaSituacaoDaLinha,
  quantidadeNaSituacao,
  SITUACOES_DA_LINHA,
} from '../../compartilhado/etiquetas';
import { instante, numero, periodoDoLog } from '../../compartilhado/formatos';

/** Os logs que as máquinas enviam. */
@Component({
  selector: 'app-logs',
  imports: [Button, Carregando, Erro, EtiquetaSituacaoDaLinha, RouterLink, TableModule],
  templateUrl: './logs.html',
})
export class Logs {
  private readonly api = inject(Api);

  protected readonly logs = rxResource({ stream: () => this.api.invoke(resumirLogs) });
  protected readonly linhas = computed(() =>
    (this.logs.hasValue() ? this.logs.value() : []).map(({ log, periodo, linhas }) => ({
      log,
      periodo: periodo ? periodoDoLog(periodo.inicio, periodo.fim) : '—',
      recebido: log.ultimoRecebimento ? instante(log.ultimoRecebimento) : 'Nunca',
      total: numero(linhas.total),
      situacoes: SITUACOES_DA_LINHA.map((s) => ({
        valor: s.valor,
        quantidade: quantidadeNaSituacao(linhas, s.valor),
      })).filter((s) => s.quantidade > 0),
    })),
  );
}
