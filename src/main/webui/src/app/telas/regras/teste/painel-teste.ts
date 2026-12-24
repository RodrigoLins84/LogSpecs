import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, input, model, signal } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Button } from 'primeng/button';
import { Message } from 'primeng/message';
import { Textarea } from 'primeng/textarea';
import { catchError, map, of, switchMap, timer } from 'rxjs';

import { Api } from '../../../api/api';
import { testarRegras } from '../../../api/functions';
import { EventoTestado, LinhasOriginais, ProblemaHttp, Teste } from '../../../api/models';
import { mensagemDeErro } from '../../../compartilhado/erros';
import { EtiquetaSeveridade } from '../../../compartilhado/etiquetas';
import { quantidade } from '../../../compartilhado/formatos';
import { ConjuntoRegras } from '../modelo';
import { agrupar } from './apresentacao';
import { TrazerLinhas } from './trazer-linhas';

/** Limite de `POST /regras/testar`. */
export const MAXIMO_DE_LINHAS = 500;
const ESPERA_PARA_TESTAR = 400;

interface Pedido {
  linhas: string[];
  conjunto: ConjuntoRegras;
  regra?: string;
}

/** Guarda o pedido junto, para saber se ainda é o que está na tela. */
type Resposta = { pedido: Pedido } & ({ teste: Teste } | { erro: unknown });

/** Linhas de log para testar as regras em edição. */
@Component({
  selector: 'app-painel-teste',
  imports: [Button, EtiquetaSeveridade, FormsModule, Message, Textarea, TrazerLinhas],
  templateUrl: './painel-teste.html',
  styleUrl: './painel-teste.css',
})
export class PainelTeste {
  private readonly api = inject(Api);

  /** As regras em edição. */
  readonly conjunto = input.required<ConjuntoRegras>();
  /** Id da regra aberta, se for uma regra. */
  readonly regra = input<string>();
  /** As linhas, uma por linha. Ficam com a tela, para não sumirem ao trocar de aba. */
  readonly texto = model.required<string>();

  protected readonly trazendo = signal(false);
  protected readonly origem = signal<string | undefined>(undefined);
  protected readonly linhas = computed(() => {
    const texto = this.texto().replace(/\n+$/, '');
    return texto ? texto.split('\n') : [];
  });
  protected readonly demais = computed(() => this.linhas().length > MAXIMO_DE_LINHAS);
  protected readonly contagem = computed(() => quantidade(this.linhas().length, 'linha', 'linhas'));

  private readonly pedido = computed<Pedido | undefined>(() =>
    this.linhas().length && !this.demais()
      ? { linhas: this.linhas(), conjunto: this.conjunto(), regra: this.regra() }
      : undefined,
  );
  private readonly tentativa = signal(0);
  /** Cada mudança cancela na hora a espera e o pedido anteriores. */
  private readonly resposta = toSignal(
    toObservable(computed(() => ({ pedido: this.pedido(), tentativa: this.tentativa() }))).pipe(
      switchMap(({ pedido }) =>
        pedido
          ? timer(ESPERA_PARA_TESTAR).pipe(switchMap(() => this.testar(pedido)))
          : of(undefined),
      ),
    ),
  );
  /** Só a resposta ao que está na tela. Durante a espera, a anterior já não vale. */
  private readonly atual = computed(() => {
    const resposta = this.resposta();
    return resposta?.pedido === this.pedido() ? resposta : undefined;
  });
  protected readonly blocos = computed(() => {
    const atual = this.atual();
    return atual && 'teste' in atual ? agrupar(atual.teste) : undefined;
  });
  protected readonly falha = computed(() => {
    const atual = this.atual();
    if (!atual || !('erro' in atual)) {
      return undefined;
    }
    const deRegras = regrasComErro(atual.erro);
    return {
      deRegras,
      texto: deRegras
        ? 'As regras têm erros, marcados nos blocos e nas abas. Corrija para ver o teste.'
        : mensagemDeErro(atual.erro),
    };
  });

  private testar(pedido: Pedido) {
    const { conjunto: regras, linhas, regra } = pedido;
    return this.api
      .invoke(testarRegras, { body: { regras, linhas, ...(regra ? { regra } : {}) } })
      .pipe(
        map((teste): Resposta => ({ pedido, teste })),
        catchError((erro: unknown) => of<Resposta>({ pedido, erro })),
      );
  }

  /** Em quantos eventos a regra aberta venceu. */
  protected readonly placar = computed(() => {
    const [regra, blocos] = [this.regra(), this.blocos()];
    if (!regra || !blocos) {
      return undefined;
    }
    const eventos = blocos.flatMap((b) => b.evento ?? []);
    const venceu = eventos.filter((e) => e.regra === regra).length;
    return `Esta regra reconheceu ${venceu} de ${quantidade(eventos.length, 'evento', 'eventos')}.`;
  });

  protected situacao(evento: EventoTestado): string {
    const { regra, regraTestada } = evento;
    const regras = this.conjunto().regras;
    const nome = regra && (regras.find((r) => r.id === regra)?.nome || regra);
    const vencedora = nome ? `Reconhecida por ${nome}` : 'Nenhuma regra reconheceu';
    if (regra && regra === this.regra()) {
      return 'Reconhecida por esta regra';
    }
    if (!regraTestada) {
      return vencedora;
    }
    return regras.find((r) => r.id === this.regra())?.ativa === false
      ? `Esta regra casa, mas está inativa. ${vencedora}`
      : `Esta regra casa, mas "${nome}" venceu, porque é testada antes`;
  }

  protected tentarDeNovo(): void {
    this.tentativa.update((n) => n + 1);
  }

  protected editar(texto: string): void {
    this.origem.set(undefined);
    this.texto.set(texto);
  }

  protected receber({ linhas, eventos, total }: LinhasOriginais): void {
    this.trazendo.set(false);
    this.texto.set(linhas.join('\n'));
    this.origem.set(
      eventos < total
        ? `Vieram os primeiros ${eventos} de ${total} eventos.`
        : `${quantidade(total, 'evento trazido', 'eventos trazidos')} da análise.`,
    );
  }
}

/** O servidor recusa testar regras inválidas e diz quais são os erros. */
function regrasComErro(erro: unknown): boolean {
  return (
    erro instanceof HttpErrorResponse &&
    !!(erro.error as Partial<ProblemaHttp> | null)?.erros?.length
  );
}
