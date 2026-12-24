import { CanDeactivateFn } from '@angular/router';

/** Uma tela que pode ter mudanças por salvar. */
export interface ComSaida {
  podeSair(): boolean | Promise<boolean>;
}

export const confirmarSaida: CanDeactivateFn<ComSaida> = (tela) => tela.podeSair();
