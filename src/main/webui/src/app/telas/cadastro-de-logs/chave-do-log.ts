import { Component, computed, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Button } from 'primeng/button';
import { Dialog } from 'primeng/dialog';
import { InputText } from 'primeng/inputtext';
import { Message } from 'primeng/message';

import { LogComChave } from '../../api/models';
import { Campo } from '../../compartilhado/campo';
import {
  arquivoDeConfiguracao,
  comando,
  configuracao,
  ENDERECO_A_PREENCHER,
  linhaDoCron,
} from './configuracao';
import { Copiavel } from './copiavel';

/** A única vez em que a chave aparece. Só fecha pelo botão: um Esc sem querer a perderia. */
@Component({
  selector: 'app-chave-do-log',
  imports: [Button, Campo, Copiavel, Dialog, FormsModule, InputText, Message],
  template: `
    <p-dialog
      [header]="'Chave de envio de ' + novo().log.nome"
      [visible]="true"
      [closable]="false"
      [closeOnEscape]="false"
      [modal]="true"
      [draggable]="false"
      [style]="{ width: '46rem' }"
    >
      <div class="formulario">
        <p-message severity="warn" icon="pi pi-exclamation-triangle">
          Copie agora: a chave não aparece de novo. Se a perder, troque por outra.
        </p-message>
        <app-campo
          rotulo="Endereço deste servidor, visto pela máquina"
          para="servidor"
          ajuda="Por exemplo, o endereço dele na VPN. Não fica gravado."
        >
          <input
            pInputText
            id="servidor"
            name="servidor"
            autocomplete="off"
            spellcheck="false"
            aria-describedby="ajuda-servidor"
            [placeholder]="exemplo"
            [(ngModel)]="servidor"
          />
        </app-campo>
        <app-copiavel [rotulo]="'Arquivo ' + arquivo()" [texto]="conteudo()" />
        <app-copiavel rotulo="Para enviar pela linha de comando" [texto]="comando()" />
        <app-copiavel rotulo="Para enviar a cada 5 minutos, no cron" [texto]="cron()" />
        <p class="discreto">
          O enviador e a recepção ainda não existem nesta versão: guarde a configuração para quando
          eles chegarem. O arquivo tem a chave, então dê a ele a permissão 600.
        </p>
        <p-button label="Já copiei a chave" icon="pi pi-check" (onClick)="fechar.emit()" />
      </div>
    </p-dialog>
  `,
  styles: `
    p {
      margin: 0;
    }
  `,
})
export class ChaveDoLog {
  readonly novo = input.required<LogComChave>();
  readonly fechar = output();

  protected readonly exemplo = ENDERECO_A_PREENCHER;
  protected readonly servidor = signal('');
  protected readonly arquivo = computed(() => arquivoDeConfiguracao(this.novo().log));
  protected readonly conteudo = computed(() =>
    configuracao(this.novo().log, this.novo().chave, this.servidor()),
  );
  protected readonly comando = computed(() => comando(this.novo().log));
  protected readonly cron = computed(() => linhaDoCron(this.novo().log));
}
