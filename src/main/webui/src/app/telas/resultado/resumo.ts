import { Component, computed, inject, input, output, viewChild } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { Button } from 'primeng/button';
import { Message } from 'primeng/message';
import { TableModule } from 'primeng/table';

import { Api } from '../../api/api';
import { listarEventos } from '../../api/functions';
import { RelatorioCompacto, RelatorioDescritivo } from '../../api/models';
import { Carregando, Erro } from '../../compartilhado/estado';
import { EtiquetaSeveridade, SEVERIDADES } from '../../compartilhado/etiquetas';
import {
  campos,
  duracao,
  horarioDoLog,
  numero,
  periodoDoLog,
  quantidade,
} from '../../compartilhado/formatos';
import { DetalheEvento } from './detalhe-evento';
import { Filtro } from './filtro';
import { Nomes, tipoDeFalha } from './nomes';
import { RelatorioDoModelo } from './relatorio-do-modelo';

const PRIMEIROS = 5;
const VALORES = 10;

const LISTAS: Record<string, string> = {
  grupos: 'grupos de linhas',
  falhasHeartbeat: 'falhas de heartbeat',
  rajadas: 'rajadas',
  naoReconhecidos: 'não reconhecidos',
  listados: 'frases do relatório em texto',
};

@Component({
  selector: 'app-resumo',
  imports: [
    Button,
    Carregando,
    DetalheEvento,
    Erro,
    EtiquetaSeveridade,
    Message,
    RelatorioDoModelo,
    TableModule,
  ],
  templateUrl: './resumo.html',
  styleUrl: './resumo.css',
})
export class Resumo {
  private readonly api = inject(Api);
  readonly analiseId = input.required<string>();
  readonly relatorio = input.required<RelatorioCompacto>();
  /** Escrito pelo modelo, se já foi gerado. */
  readonly descritivo = input<RelatorioDescritivo>();
  readonly nomes = input.required<Nomes>();
  readonly verEventos = output<Partial<Filtro>>();
  readonly verAba = output<string>();
  protected readonly detalhe = viewChild.required(DetalheEvento);

  protected readonly horarioDoLog = horarioDoLog;
  protected readonly numero = numero;
  protected readonly quantidade = quantidade;
  protected readonly PRIMEIROS = PRIMEIROS;

  protected readonly totalCriticos = computed(() => this.relatorio().porSeveridade['CRITICO'] ?? 0);
  protected readonly criticos = rxResource({
    params: () => (this.totalCriticos() > 0 ? this.analiseId() : undefined),
    stream: ({ params }) =>
      this.api.invoke(listarEventos, { id: params, severidade: ['CRITICO'], tamanho: PRIMEIROS }),
  });

  /** As listas do relatório têm limite; o que passou dele está em `cortados`. */
  protected readonly totalFalhas = computed(
    () =>
      this.relatorio().falhasHeartbeat.length +
      (this.relatorio().cortados?.['falhasHeartbeat'] ?? 0),
  );
  protected readonly falhas = computed(() =>
    this.relatorio()
      .falhasHeartbeat.slice(0, PRIMEIROS)
      .map((f) => ({
        nome: this.nomes().heartbeat(f.heartbeat),
        serie: campos(f.chave),
        tipo: tipoDeFalha(f.tipo),
        periodo: periodoDoLog(f.de, f.ate),
        duracao: duracao(f.segundos),
        perdidas: quantidade(f.ocorrenciasPerdidas, 'ocorrência perdida', 'ocorrências perdidas'),
        logSemLinhas: f.logSemLinhas,
      })),
  );
  protected readonly totalRajadas = computed(
    () => this.relatorio().rajadas.length + (this.relatorio().cortados?.['rajadas'] ?? 0),
  );
  protected readonly rajadas = computed(() =>
    this.relatorio().rajadas.map((r) => ({
      ...r,
      nome: this.nomes().regra(r.regra),
      detalhe: campos({ host: r.host, ...r.campos }),
      periodo: periodoDoLog(r.de, r.ate),
      vezes: quantidade(r.quantidade, 'vez', 'vezes'),
    })),
  );

  protected readonly severidades = computed(() =>
    SEVERIDADES.map(({ valor }) => ({
      valor,
      quantidade: this.relatorio().porSeveridade[valor] ?? 0,
    })),
  );
  protected readonly regras = computed(() =>
    Object.entries(this.relatorio().porRegra)
      .map(([id, eventos]) => ({ id, nome: this.nomes().regra(id), eventos }))
      .sort((a, b) => b.eventos - a.eventos),
  );
  protected readonly distribuicoes = computed(() =>
    Object.entries(this.relatorio().distribuicoes).flatMap(([regra, porCampo]) =>
      Object.entries(porCampo).map(([campo, valores]) => {
        // O JavaScript põe chaves numéricas em ordem crescente, então a ordem do JSON se perde.
        const itens = Object.entries(valores).sort((a, b) => b[1] - a[1]);
        return {
          titulo: `${this.nomes().regra(regra)}: ${campo}`,
          valores: itens.slice(0, VALORES),
          outros: itens.length - VALORES,
        };
      }),
    ),
  );
  protected readonly cortes = computed(() =>
    Object.entries(this.relatorio().cortados ?? {}).map(
      ([lista, n]) => `${numero(n)} em ${LISTAS[lista] ?? this.distribuicaoCortada(lista)}`,
    ),
  );

  private distribuicaoCortada(lista: string): string {
    return `valores de ${this.nomes().regra(lista.replace(/^distribuicoes\./, ''))}`;
  }
}
