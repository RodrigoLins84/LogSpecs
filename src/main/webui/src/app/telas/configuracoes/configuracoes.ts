import { Component, computed, DestroyRef, inject, linkedSignal, signal } from '@angular/core';
import { rxResource, takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Button } from 'primeng/button';
import { InputText } from 'primeng/inputtext';
import { Message } from 'primeng/message';
import { Select } from 'primeng/select';

import { Api } from '../../api/api';
import {
  gravarConfiguracaoDoAssistente,
  listarModelos,
  obterConfiguracaoDoAssistente,
} from '../../api/functions';
import { Configuracao } from '../../api/models';
import { mensagemDeErro } from '../../compartilhado/erros';
import { Carregando, Erro } from '../../compartilhado/estado';
import { quantidade } from '../../compartilhado/formatos';
import { pequeno } from './modelos';

@Component({
  selector: 'app-configuracoes',
  imports: [Button, Carregando, Erro, FormsModule, InputText, Message, Select],
  templateUrl: './configuracoes.html',
  styleUrl: './configuracoes.css',
})
export class Configuracoes {
  private readonly api = inject(Api);
  private readonly destruicao = inject(DestroyRef);

  protected readonly quantidade = quantidade;

  protected readonly gravada = rxResource({
    stream: () => this.api.invoke(obterConfiguracaoDoAssistente),
  });
  private readonly atual = computed(() =>
    this.gravada.hasValue() ? this.gravada.value() : undefined,
  );
  /** Separado de `atual`: escolher o modelo não muda o endereço, então não testa a conexão de novo. */
  private readonly enderecoGravado = computed(() => this.atual()?.endereco);
  protected readonly endereco = linkedSignal(() => this.atual()?.endereco ?? '');
  protected readonly modelo = computed(() => this.atual()?.modelo);
  protected readonly enderecoMudou = computed(() => this.endereco() !== this.atual()?.endereco);

  /** Um teste novo a cada gravação do endereço. */
  private readonly testes = signal(0);
  protected readonly modelos = rxResource({
    params: () => {
      const endereco = this.enderecoGravado();
      return endereco === undefined ? undefined : { endereco, teste: this.testes() };
    },
    stream: () => this.api.invoke(listarModelos),
  });
  protected readonly nomes = computed(() =>
    this.modelos.hasValue() ? this.modelos.value().modelos : [],
  );
  protected readonly falhaDoTeste = computed(() => {
    const erro = this.modelos.error();
    return erro && mensagemDeErro(erro);
  });
  protected readonly modeloSumiu = computed(() => {
    const modelo = this.modelo();
    return !!modelo && this.modelos.hasValue() && !this.nomes().includes(modelo);
  });
  protected readonly modeloPequeno = computed(() => pequeno(this.modelo() ?? ''));

  protected readonly gravando = signal(false);
  protected readonly falha = signal<string | undefined>(undefined);
  protected readonly aviso = signal<string | undefined>(undefined);

  protected testar(): void {
    this.gravar({ endereco: this.endereco(), modelo: this.modelo() }, () =>
      this.testes.update((n) => n + 1),
    );
  }

  protected escolher(modelo: string): void {
    const endereco = this.atual()?.endereco;
    if (endereco) {
      this.gravar({ endereco, modelo }, () => this.aviso.set(`Modelo ${modelo} salvo.`));
    }
  }

  private gravar(nova: Configuracao, depois: () => void): void {
    if (this.gravando()) {
      return;
    }
    this.gravando.set(true);
    this.falha.set(undefined);
    this.aviso.set(undefined);
    this.api
      .invoke(gravarConfiguracaoDoAssistente, { body: nova })
      .pipe(takeUntilDestroyed(this.destruicao))
      .subscribe({
        next: (gravada) => {
          this.gravando.set(false);
          // Escolher o modelo não pode apagar um endereço que ainda está sendo digitado.
          const digitado = this.endereco();
          this.gravada.set(gravada);
          this.endereco.set(digitado === nova.endereco ? gravada.endereco : digitado);
          depois();
        },
        error: (e: unknown) => {
          this.gravando.set(false);
          this.falha.set(mensagemDeErro(e));
        },
      });
  }
}
