import { Component, computed, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Button } from 'primeng/button';
import { Message } from 'primeng/message';

import { MensagemAgrupada, PedidoDeSugestaoDeRegra } from '../../api/models';
import { Assistente } from '../../compartilhado/assistente';
import { Carregando } from '../../compartilhado/estado';
import { Origem } from '../../compartilhado/origem';
import { Sugestoes } from '../../compartilhado/sugestoes';
import { EscolherLinhas } from './escolher-linhas';
import { Nomes } from './nomes';

const MAXIMO_DE_MENSAGENS = 40;

/** Botão que pede uma regra ao modelo, o andamento e o caminho para o editor. Nada é salvo aqui. */
@Component({
  selector: 'app-sugerir-regra',
  imports: [Button, Carregando, EscolherLinhas, Message, RouterLink],
  template: `
    <div class="acao">
      <p-button
        label="Sugerir regra"
        icon="pi pi-sparkles"
        size="small"
        [disabled]="!!assistente.motivo() || !!impedimento() || ocupado()"
        (onClick)="escolhendo.set(true)"
      />
      @if (!assistente.motivo()) {
        <span class="discreto" role="status">{{
          impedimento() ?? 'O modelo recebe só as mensagens, e a regra abre no editor sem salvar.'
        }}</span>
      }
    </div>
    @if (sugestoes.falha(); as f) {
      <p-message severity="error" icon="pi pi-times-circle" [text]="f" />
    }
    @if (sugestoes.andamento(); as a) {
      <section class="acao" aria-label="Sugestão de regra">
        @switch (a.situacao) {
          @case ('EM_ANDAMENTO') {
            <app-carregando
              [texto]="
                'O modelo está montando a regra' +
                deOutra() +
                '. Tentativa ' +
                a.tentativa +
                ' de ' +
                a.tentativas +
                '. Você pode sair desta tela.'
              "
            />
            <p-button
              label="Cancelar sugestão"
              icon="pi pi-times"
              size="small"
              severity="secondary"
              [outlined]="true"
              (onClick)="sugestoes.cancelar()"
            />
          }
          @case ('FALHOU') {
            <p-message severity="error" icon="pi pi-times-circle">
              A sugestão{{ deOutra() }} falhou. {{ a.erro }}
            </p-message>
            <p-button
              label="Dispensar"
              size="small"
              [text]="true"
              (onClick)="sugestoes.cancelar()"
            />
          }
          @default {
            <span role="status">
              @if (a.sugestao?.valida) {
                A regra sugerida{{ deOutra() }} está pronta e casa com o que você escolheu.
              } @else {
                A melhor sugestão{{ deOutra() }} ainda tem erros. Dá para corrigir nos blocos.
              }
            </span>
            <a class="p-button p-button-sm" routerLink="/regras" [queryParams]="{ sugestao: a.id }"
              >Abrir no editor</a
            >
            <p-button
              label="Descartar"
              size="small"
              [text]="true"
              (onClick)="sugestoes.cancelar()"
            />
          }
        }
      </section>
    }
    @if (escolhendo()) {
      <app-escolher-linhas
        [origem]="origem()"
        [marcadas]="marcadas()"
        [nomes]="nomes()"
        (escolhida)="pedir($event)"
        (fechar)="escolhendo.set(false)"
      />
    }
  `,
  styles: `
    :host {
      display: flex;
      flex-direction: column;
      gap: 0.75rem;
      margin-block: 0.75rem;
    }
    .acao {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 0.75rem;
    }
  `,
})
export class SugerirRegra {
  protected readonly assistente = inject(Assistente);
  protected readonly sugestoes = inject(Sugestoes);

  readonly origem = input.required<Origem>();
  readonly marcadas = input.required<readonly MensagemAgrupada[]>();
  readonly nomes = input.required<Nomes>();

  protected readonly escolhendo = signal(false);
  protected readonly ocupado = computed(
    () => this.sugestoes.iniciando() || this.sugestoes.andamento()?.situacao === 'EM_ANDAMENTO',
  );
  protected readonly impedimento = computed(() => {
    const total = this.marcadas().length;
    if (total === 0) {
      return 'Marque as mensagens que a regra deve reconhecer.';
    }
    return total > MAXIMO_DE_MENSAGENS
      ? `São ${total} mensagens marcadas, e o limite é ${MAXIMO_DE_MENSAGENS}.`
      : undefined;
  });
  protected readonly deOutra = computed(() => {
    const { analiseId, logId } = this.sugestoes.andamento() ?? {};
    const origem = this.origem();
    if ('logId' in origem ? origem.logId === logId : origem.analiseId === analiseId) {
      return '';
    }
    if (logId) {
      return 'logId' in origem ? ', de outro log,' : ', de um log de máquina,';
    }
    return 'logId' in origem ? ', de uma análise,' : ', de outra análise,';
  });

  protected pedir(pedido: PedidoDeSugestaoDeRegra): void {
    this.escolhendo.set(false);
    this.sugestoes.iniciar(pedido);
  }
}
