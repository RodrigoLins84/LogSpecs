import { HttpEventType } from '@angular/common/http';
import {
  afterNextRender,
  Component,
  computed,
  DestroyRef,
  ElementRef,
  inject,
  Injector,
  linkedSignal,
  signal,
  viewChildren,
} from '@angular/core';
import { rxResource, takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { Button } from 'primeng/button';
import { DatePicker } from 'primeng/datepicker';
import { FileSelectEvent, FileUpload } from 'primeng/fileupload';
import { Message } from 'primeng/message';
import { ProgressBar } from 'primeng/progressbar';
import { Select } from 'primeng/select';
import { Subscription } from 'rxjs';

import { Api } from '../../api/api';
import { listarConjuntos, listarVersoes } from '../../api/functions';
import { mensagemDeErro } from '../../compartilhado/erros';
import { Carregando, Erro } from '../../compartilhado/estado';
import { dataIso, instante, tamanho } from '../../compartilhado/formatos';
import { EnvioDeAnalise } from './envio';
import { acrescentar, MAXIMO_POR_ENVIO, mover, tamanhoTotal } from './ordem';

@Component({
  selector: 'app-nova-analise',
  imports: [
    Button,
    Carregando,
    DatePicker,
    Erro,
    FileUpload,
    FormsModule,
    Message,
    ProgressBar,
    Select,
  ],
  templateUrl: './nova-analise.html',
  styleUrl: './nova-analise.css',
})
export class NovaAnalise {
  private readonly api = inject(Api);
  private readonly envio = inject(EnvioDeAnalise);
  private readonly roteador = inject(Router);
  private readonly destruicao = inject(DestroyRef);
  private readonly injetor = inject(Injector);
  private readonly itens = viewChildren<ElementRef<HTMLElement>>('item');

  protected readonly tamanho = tamanho;

  protected readonly conjuntos = rxResource({ stream: () => this.api.invoke(listarConjuntos) });
  protected readonly conjuntoId = linkedSignal<string | undefined>(() =>
    this.conjuntos.hasValue() ? this.conjuntos.value()[0]?.id : undefined,
  );
  protected readonly versoes = rxResource({
    params: () => this.conjuntoId(),
    stream: ({ params }) => this.api.invoke(listarVersoes, { id: params }),
  });
  protected readonly opcoesDeVersao = computed(() =>
    (this.versoes.hasValue() ? this.versoes.value() : []).map((v) => ({
      id: v.id,
      nome:
        `Versão ${v.numero}, de ${instante(v.criadoEm)}` +
        (v.comentario ? `: ${v.comentario}` : ''),
    })),
  );
  /** A mais nova, até o usuário escolher outra. */
  protected readonly versaoId = linkedSignal<string | undefined>(
    () => this.opcoesDeVersao()[0]?.id,
  );

  protected readonly arquivos = signal<File[]>([]);
  protected readonly recusas = signal<string[]>([]);
  protected readonly dataReferencia = signal<Date | null>(new Date());
  protected readonly anuncio = signal('');

  protected readonly tentou = signal(false);
  protected readonly faltas = computed(() => ({
    arquivos:
      this.arquivos().length === 0
        ? 'Escolha ao menos um arquivo.'
        : tamanhoTotal(this.arquivos()) > MAXIMO_POR_ENVIO
          ? 'A soma dos arquivos passa de 1 GB. Remova algum e envie em outra análise.'
          : undefined,
    data: this.dataReferencia() ? undefined : 'Informe uma data válida, como 31/12/2026.',
    versao: this.versaoId() ? undefined : 'Escolha a versão das regras.',
  }));

  protected readonly progresso = signal<number | undefined>(undefined);
  /** Depois de tudo enviado, cancelar já não impediria a análise. */
  protected readonly enviando = computed(() => (this.progresso() ?? 100) < 100);
  protected readonly erro = signal<string | undefined>(undefined);
  private pedido?: Subscription;

  protected escolher(evento: FileSelectEvent, seletor: FileUpload): void {
    const { arquivos, recusas } = acrescentar(this.arquivos(), Array.from(evento.files));
    this.arquivos.set(arquivos);
    this.recusas.set(recusas);
    // A lista desta tela é a que vale. Limpar permite escolher de novo um arquivo removido.
    seletor.clear();
  }

  protected mudarPosicao(de: number, passo: -1 | 1): void {
    const nome = this.arquivos()[de].name;
    const para = de + passo;
    this.arquivos.update((a) => mover(a, de, para));
    this.anuncio.set(`${nome}: posição ${para + 1} de ${this.arquivos().length}.`);
    this.focar(para, passo === -1 ? '.subir' : '.descer');
  }

  protected remover(posicao: number): void {
    const nome = this.arquivos()[posicao].name;
    this.arquivos.update((a) => a.filter((_, i) => i !== posicao));
    this.recusas.set([]);
    this.anuncio.set(`${nome} removido.`);
    this.focar(Math.min(posicao, this.arquivos().length - 1), '.remover');
  }

  /** Mudar a lista tira o foco do botão usado. Na ponta da lista, ele fica desativado: vale o vizinho. */
  private focar(posicao: number, botao: string): void {
    afterNextRender(
      () => {
        const item = this.itens()[posicao]?.nativeElement;
        const alvo =
          item?.querySelector<HTMLElement>(`${botao} button:enabled`) ??
          item?.querySelector<HTMLElement>('button:enabled');
        alvo?.focus();
      },
      { injector: this.injetor },
    );
  }

  protected enviar(): void {
    this.tentou.set(true);
    const { arquivos, data, versao } = this.faltas();
    const [dataReferencia, versaoRegrasId] = [this.dataReferencia(), this.versaoId()];
    if (arquivos || data || versao || !dataReferencia || !versaoRegrasId || this.pedido) {
      return;
    }
    this.erro.set(undefined);
    this.progresso.set(0);
    this.pedido = this.envio
      .enviar({
        arquivos: this.arquivos(),
        dataReferencia: dataIso(dataReferencia),
        versaoRegrasId,
      })
      .pipe(takeUntilDestroyed(this.destruicao))
      .subscribe({
        next: (evento) => {
          if (evento.type === HttpEventType.UploadProgress && evento.total) {
            this.progresso.set(Math.floor((100 * evento.loaded) / evento.total));
          } else if (evento.type === HttpEventType.Response && evento.body) {
            void this.roteador.navigate(['/analises', evento.body.id]);
          }
        },
        error: (e: unknown) => {
          this.parar();
          this.erro.set(mensagemDeErro(e));
        },
      });
  }

  protected cancelar(): void {
    this.pedido?.unsubscribe();
    this.parar();
  }

  private parar(): void {
    this.pedido = undefined;
    this.progresso.set(undefined);
  }
}
