import { Component, computed, inject, input, linkedSignal, output } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Button } from 'primeng/button';
import { MultiSelect } from 'primeng/multiselect';
import { Select } from 'primeng/select';

import { Api } from '../../../api/api';
import { listarAnalises, sugerirHeartbeat } from '../../../api/functions';
import { Carregando, Erro } from '../../../compartilhado/estado';
import { numero, quantidade } from '../../../compartilhado/formatos';
import { ConjuntoRegras, Heartbeat, variaveisDaRegra } from '../modelo';
import { opcoesDeAnalise } from './analises';

export type Medida = Required<
  Pick<Heartbeat, 'regra' | 'chave' | 'intervaloSegundos' | 'toleranciaSegundos'>
>;

/** Mede em uma análise de quanto em quanto tempo uma regra se repete, e sugere os números do heartbeat. */
@Component({
  selector: 'app-assistente-heartbeat',
  imports: [Button, Carregando, Erro, FormsModule, MultiSelect, Select],
  template: `
    <section aria-label="Medir o intervalo">
      <h2>Medir o intervalo</h2>
      @if (analises.error(); as erro) {
        <app-erro [erro]="erro" (tentar)="analises.reload()" />
      } @else if (!analises.hasValue()) {
        <app-carregando />
      } @else if (opcoes().length === 0) {
        <p class="discreto">
          Analise um log primeiro. O intervalo é medido nos eventos de uma análise concluída.
        </p>
      } @else {
        <label for="medir-analise">Análise</label>
        <p-select
          inputId="medir-analise"
          [options]="opcoes()"
          optionLabel="nome"
          optionValue="id"
          [(ngModel)]="analise"
          appendTo="body"
        />
        <label for="medir-regra">Regra</label>
        <p-select
          inputId="medir-regra"
          [options]="regras()"
          optionLabel="nome"
          optionValue="id"
          [(ngModel)]="regra"
          placeholder="Escolha a regra"
          [filter]="true"
          filterBy="nome"
          appendTo="body"
        />
        @if (variaveis().length) {
          <label for="medir-chave">Uma série para cada</label>
          <p-multiselect
            inputId="medir-chave"
            [options]="variaveis()"
            [(ngModel)]="chave"
            placeholder="Todas juntas"
            [showToggleAll]="false"
            appendTo="body"
          />
        }
        <p class="discreto">
          Vale o que a análise reconheceu. Uma regra nova só aparece depois de salvar e reprocessar.
        </p>
        @if (sugestao.error(); as erro) {
          <app-erro [erro]="erro" (tentar)="sugestao.reload()" />
        } @else if (sugestao.isLoading()) {
          <app-carregando texto="Medindo…" />
        } @else if (sugestao.hasValue()) {
          @let s = sugestao.value();
          <dl>
            <dt>Ocorrências</dt>
            <dd>{{ numero(s.ocorrencias) }}, em {{ quantidade(s.series, 'série', 'séries') }}</dd>
            <dt>Menor intervalo</dt>
            <dd>{{ segundos(s.menorSegundos) }}</dd>
            <dt>Intervalo do meio</dt>
            <dd>{{ segundos(s.intervaloSegundos) }}</dd>
            <dt>Maior intervalo</dt>
            <dd>{{ segundos(s.maiorSegundos) }}</dd>
          </dl>
          <p>
            Sugestão: a cada <strong>{{ segundos(s.intervaloSegundos) }}</strong>, com tolerância de
            <strong>{{ segundos(s.toleranciaSegundos) }}</strong>.
            @if (s.acimaDoLimite) {
              Com ela, {{ quantidade(s.acimaDoLimite, 'intervalo', 'intervalos') }} de
              {{ numero(s.distancias) }} seriam falha.
            } @else {
              Com ela, nenhum dos intervalos medidos seria falha.
            }
          </p>
          @if (!somenteLeitura()) {
            <p-button label="Usar a sugestão" icon="pi pi-check" (onClick)="usar()" />
          }
        }
      }
    </section>
  `,
  styles: `
    :host {
      display: flex;
      flex: 1;
      min-width: 0;
    }
    section {
      position: relative;
      display: flex;
      flex: 1;
      flex-direction: column;
      gap: 0.5rem;
      min-width: 0;
      padding: 0.5rem;
      overflow: auto;
    }
    h2,
    p {
      margin: 0;
    }
    dl {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: 0.25rem 1rem;
      margin: 0;
    }
    dt {
      font-weight: 600;
    }
    dd {
      margin: 0;
    }
  `,
})
export class AssistenteHeartbeat {
  private readonly api = inject(Api);

  readonly conjunto = input.required<ConjuntoRegras>();
  readonly heartbeat = input.required<Heartbeat>();
  readonly somenteLeitura = input(false);
  readonly aceita = output<Medida>();

  protected readonly numero = numero;
  protected readonly quantidade = quantidade;

  protected readonly analises = rxResource({ stream: () => this.api.invoke(listarAnalises) });
  protected readonly opcoes = computed(() =>
    opcoesDeAnalise(this.analises.hasValue() ? this.analises.value() : []),
  );
  protected readonly analise = linkedSignal(() => this.opcoes()[0]?.id);

  protected readonly regras = computed(() =>
    this.conjunto().regras.map(({ id, nome }) => ({ id, nome: nome || id })),
  );
  /** Acompanha o bloco até o usuário escolher outra aqui. */
  protected readonly regra = linkedSignal(() => this.heartbeat().regra);
  private readonly chaveDoBloco = computed(() => (this.heartbeat().chave ?? []).join(','));
  protected readonly variaveis = computed(() => {
    const regra = this.conjunto().regras.find((r) => r.id === this.regra());
    return regra ? variaveisDaRegra(regra, this.conjunto()) : [];
  });
  protected readonly chave = linkedSignal<string[]>(() => {
    const doBloco = this.regra() === this.heartbeat().regra ? this.chaveDoBloco() : '';
    return doBloco ? doBloco.split(',') : [];
  });

  protected readonly sugestao = rxResource({
    params: () => {
      const [analiseId, regra] = [this.analise(), this.regra()];
      return analiseId && regra ? { analiseId, regra, chave: this.chave() } : undefined;
    },
    stream: ({ params }) => this.api.invoke(sugerirHeartbeat, { body: params }),
  });

  protected segundos(valor: number): string {
    return `${valor.toLocaleString('pt-BR', { maximumFractionDigits: 3 })} s`;
  }

  protected usar(): void {
    if (this.sugestao.hasValue()) {
      const { intervaloSegundos, toleranciaSegundos } = this.sugestao.value();
      this.aceita.emit({
        regra: this.regra(),
        chave: this.chave(),
        intervaloSegundos,
        toleranciaSegundos,
      });
    }
  }
}
