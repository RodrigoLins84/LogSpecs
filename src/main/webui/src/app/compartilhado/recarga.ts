import { effect, Resource } from '@angular/core';

const INTERVALO = 1500;

/** Pede de novo enquanto houver algo em andamento. Só conta o tempo depois da resposta anterior. */
export function recarregarEnquanto(
  recurso: Resource<unknown> & { reload(): boolean },
  emAndamento: () => boolean,
): void {
  effect((aoLimpar) => {
    if (!recurso.isLoading() && recurso.hasValue() && emAndamento()) {
      const espera = setTimeout(() => recurso.reload(), INTERVALO);
      aoLimpar(() => clearTimeout(espera));
    }
  });
}
