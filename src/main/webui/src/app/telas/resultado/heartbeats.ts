import { Component, computed, inject, input, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { Button } from 'primeng/button';
import { Message } from 'primeng/message';
import { TableModule } from 'primeng/table';

import { Api } from '../../api/api';
import { obterHeartbeats } from '../../api/functions';
import { Falha } from '../../api/models';
import { Carregando, Erro } from '../../compartilhado/estado';
import { EtiquetaSeveridade } from '../../compartilhado/etiquetas';
import { campos, duracao, horarioDoLog, numero, quantidade } from '../../compartilhado/formatos';
import { Escala, Faixa, faixas, LARGURA } from './linha-do-tempo';
import { tipoDeFalha } from './nomes';

const FAIXAS_POR_VEZ = 20;
const MARCAS = 5;

@Component({
  selector: 'app-heartbeats',
  imports: [Button, Carregando, Erro, EtiquetaSeveridade, Message, TableModule],
  templateUrl: './heartbeats.html',
  styleUrl: './heartbeats.css',
})
export class Heartbeats {
  private readonly api = inject(Api);
  readonly analiseId = input.required<string>();

  protected readonly LARGURA = LARGURA;
  protected readonly horarioDoLog = horarioDoLog;
  protected readonly numero = numero;
  protected readonly quantidade = quantidade;

  protected readonly dados = rxResource({
    params: () => this.analiseId(),
    stream: ({ params }) => this.api.invoke(obterHeartbeats, { id: params }),
  });
  private readonly limites = signal<Record<string, number>>({});

  private readonly escala = computed(() => {
    const d = this.dados.hasValue() ? this.dados.value() : undefined;
    return d?.inicioLog && d.fimLog ? new Escala(d.inicioLog, d.fimLog) : undefined;
  });
  protected readonly marcas = computed(() => this.escala()?.marcas(MARCAS) ?? []);
  private readonly desenhos = computed(() => {
    const escala = this.escala();
    return escala && this.dados.hasValue()
      ? this.dados.value().heartbeats.map((h) => ({
          heartbeat: h,
          ritmo: `a cada ${duracao(h.intervaloSegundos)}, com tolerância de ${duracao(h.toleranciaSegundos)}`,
          faixas: faixas(escala, h).map((f) => ({
            ...f,
            nome: campos(f.chave),
            descricao: descrever(f),
          })),
        }))
      : [];
  });
  protected readonly heartbeats = computed(() =>
    this.desenhos().map((d) => {
      const visiveis = d.faixas.slice(0, this.limites()[d.heartbeat.id] ?? FAIXAS_POR_VEZ);
      return { ...d, visiveis, escondidas: d.faixas.length - visiveis.length };
    }),
  );
  protected readonly falhas = computed(() =>
    (this.dados.hasValue() ? this.dados.value().heartbeats : []).flatMap((h) =>
      h.falhas.map((f) => ({
        nome: h.nome,
        severidade: h.severidade,
        serie: campos(f.chave) || '—',
        tipo: tipoDeFalha(f.tipo),
        de: horarioDoLog(f.de),
        ate: horarioDoLog(f.ate),
        duracao: duracao(f.segundos),
        perdidas: numero(f.ocorrenciasPerdidas),
        parou: oQueParou(f),
      })),
    ),
  );

  protected mostrarMais(id: string): void {
    this.limites.update((l) => ({ ...l, [id]: (l[id] ?? FAIXAS_POR_VEZ) + FAIXAS_POR_VEZ }));
  }

  protected tituloDaFalha(f: Falha): string {
    return `${tipoDeFalha(f.tipo)}: ${horarioDoLog(f.de)} a ${horarioDoLog(f.ate)}, ${duracao(f.segundos)}. ${oQueParou(f)}.`;
  }
}

function oQueParou(falha: Falha): string {
  return falha.logSemLinhas ? 'O log inteiro parou' : 'Só esta tarefa parou';
}

function descrever(faixa: Faixa): string {
  const serie = campos(faixa.chave);
  const falhas = quantidade(faixa.falhas.length, 'falha', 'falhas');
  return (
    `Linha do tempo${serie ? ` de ${serie}` : ''}: ` +
    `${quantidade(faixa.ocorrencias, 'ocorrência', 'ocorrências')}, ` +
    (faixa.falhas.length ? `${falhas}, na tabela abaixo` : 'sem falhas')
  );
}
