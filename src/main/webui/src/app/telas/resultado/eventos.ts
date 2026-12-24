import { Component, computed, inject, input, linkedSignal, model, viewChild } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Button } from 'primeng/button';
import { Checkbox } from 'primeng/checkbox';
import { InputText } from 'primeng/inputtext';
import { MultiSelect } from 'primeng/multiselect';
import { Select } from 'primeng/select';
import { TableLazyLoadEvent, TableModule } from 'primeng/table';

import { Api } from '../../api/api';
import { listarEventos } from '../../api/functions';
import { Pagina } from '../../api/models';
import { Carregando, Erro } from '../../compartilhado/estado';
import { EtiquetaSeveridade, SEVERIDADES } from '../../compartilhado/etiquetas';
import { horarioDoLog, quantidade } from '../../compartilhado/formatos';
import { DetalheEvento } from './detalhe-evento';
import { filtrando, Filtro, parametros, SEM_FILTRO } from './filtro';
import { Nomes } from './nomes';

@Component({
  selector: 'app-eventos',
  imports: [
    Button,
    Carregando,
    Checkbox,
    DetalheEvento,
    Erro,
    EtiquetaSeveridade,
    FormsModule,
    InputText,
    MultiSelect,
    Select,
    TableModule,
  ],
  templateUrl: './eventos.html',
  styleUrl: './eventos.css',
})
export class Eventos {
  private readonly api = inject(Api);
  readonly analiseId = input.required<string>();
  readonly nomes = input.required<Nomes>();
  readonly porRegra = input.required<Record<string, number>>();
  readonly filtro = model.required<Filtro>();
  protected readonly detalhe = viewChild.required(DetalheEvento);

  protected readonly severidades = SEVERIDADES;
  protected readonly horarioDoLog = horarioDoLog;
  protected readonly quantidade = quantidade;

  /** O que está nos campos. Só vale depois de "Filtrar". */
  protected readonly rascunho = linkedSignal<Filtro>(() => ({ ...this.filtro() }));
  protected readonly filtrando = computed(() => filtrando(this.filtro()));
  protected readonly regras = computed(() =>
    Object.keys(this.porRegra())
      .map((id) => ({ valor: id, nome: this.nomes().regra(id) }))
      .sort((a, b) => a.nome.localeCompare(b.nome, 'pt-BR')),
  );

  /** Um filtro novo volta para a primeira página. */
  protected readonly posicao = linkedSignal<Filtro, { primeiro: number; tamanho: number }>({
    source: this.filtro,
    computation: (_, anterior) => ({ primeiro: 0, tamanho: anterior?.value.tamanho ?? 50 }),
  });
  protected readonly pagina = rxResource({
    params: () => ({
      id: this.analiseId(),
      ...parametros(this.filtro()),
      pagina: Math.floor(this.posicao().primeiro / this.posicao().tamanho),
      tamanho: this.posicao().tamanho,
    }),
    stream: ({ params }) => this.api.invoke(listarEventos, params),
  });
  /** A página anterior fica na tela enquanto a próxima não chega. */
  protected readonly visivel = linkedSignal<Pagina | undefined, Pagina | undefined>({
    source: () => (this.pagina.hasValue() ? this.pagina.value() : undefined),
    computation: (nova, anterior) => nova ?? anterior?.value,
  });

  protected mudar(parte: Partial<Filtro>): void {
    this.rascunho.update((r) => ({ ...r, ...parte }));
  }

  protected filtrar(): void {
    this.filtro.set({ ...this.rascunho() });
  }

  protected limpar(): void {
    this.filtro.set({ ...SEM_FILTRO });
  }

  protected paginar(evento: TableLazyLoadEvent): void {
    const nova = { primeiro: evento.first ?? 0, tamanho: evento.rows ?? 50 };
    const atual = this.posicao();
    if (nova.primeiro !== atual.primeiro || nova.tamanho !== atual.tamanho) {
      this.posicao.set(nova);
    }
  }
}
