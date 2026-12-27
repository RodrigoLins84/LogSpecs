import { HttpErrorResponse } from '@angular/common/http';
import { inject, Injectable, signal } from '@angular/core';
import { catchError, EMPTY, exhaustMap, of, Subscription, takeWhile, tap, timer } from 'rxjs';

import { Api } from '../api/api';
import { cancelarSugestao, obterSugestao, sugerirRegra } from '../api/functions';
import { Andamento, PedidoDeSugestaoDeRegra } from '../api/models';
import { mensagemDeErro } from './erros';

const INTERVALO = 2000;
const GUARDADA = 'logspec.sugestao';

/**
 * A sugestão de regra em andamento. O servidor cuida do modelo, e esta tela só pergunta se já terminou: dá para trocar
 * de tela ou recarregar a página durante a espera.
 */
@Injectable({ providedIn: 'root' })
export class Sugestoes {
  private readonly api = inject(Api);

  readonly andamento = signal<Andamento | undefined>(undefined);
  /** Por que não deu para começar ou para acompanhar. */
  readonly falha = signal<string | undefined>(undefined);
  readonly iniciando = signal(false);
  private consulta?: Subscription;

  constructor() {
    const id = localStorage.getItem(GUARDADA);
    if (id) {
      this.acompanhar(id);
    }
  }

  iniciar(pedido: PedidoDeSugestaoDeRegra): void {
    this.esquecer();
    this.iniciando.set(true);
    this.api.invoke(sugerirRegra, { body: pedido }).subscribe({
      next: (andamento) => {
        this.iniciando.set(false);
        this.andamento.set(andamento);
        localStorage.setItem(GUARDADA, andamento.id);
        this.acompanhar(andamento.id);
      },
      error: (e: unknown) => {
        this.iniciando.set(false);
        this.falha.set(mensagemDeErro(e));
      },
    });
  }

  /** Cancela a que está em andamento ou descarta a que terminou. */
  cancelar(): void {
    const id = this.andamento()?.id;
    this.esquecer();
    if (id) {
      this.api.invoke(cancelarSugestao, { id }).subscribe({
        error: (e: unknown) => this.falha.set(mensagemDeErro(e)),
      });
    }
  }

  private esquecer(): void {
    this.consulta?.unsubscribe();
    localStorage.removeItem(GUARDADA);
    this.andamento.set(undefined);
    this.falha.set(undefined);
  }

  private acompanhar(id: string): void {
    this.consulta = timer(this.andamento() ? INTERVALO : 0, INTERVALO)
      .pipe(
        exhaustMap(() => this.api.invoke(obterSugestao, { id }).pipe(catchError(this.aoFalhar))),
        tap((andamento) => {
          if (andamento) {
            this.falha.set(undefined);
            this.andamento.set(andamento);
          }
        }),
        takeWhile((andamento) => andamento?.situacao === 'EM_ANDAMENTO'),
      )
      .subscribe();
  }

  /** Sem resposta, continua perguntando: o modelo pode ainda estar trabalhando. */
  private readonly aoFalhar = (erro: unknown) => {
    if (erro instanceof HttpErrorResponse && erro.status === 404) {
      const havia = !!this.andamento();
      this.esquecer();
      // Ao abrir a página, uma sugestão antiga que já expirou não interessa.
      this.falha.set(havia ? mensagemDeErro(erro) : undefined);
      return of(undefined);
    }
    this.falha.set(mensagemDeErro(erro));
    return EMPTY;
  };
}
