import { provideHttpClient } from '@angular/common/http';
import { ApplicationConfig, provideBrowserGlobalErrorListeners } from '@angular/core';
import { provideRouter, withComponentInputBinding } from '@angular/router';
import Aura from '@primeuix/themes/aura';
import { providePrimeNG } from 'primeng/config';

import { routes } from './app.routes';
import { CLASSE_ESCURO } from './compartilhado/tema';
import { TEXTOS_PRIMENG } from './compartilhado/textos-primeng';

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideHttpClient(),
    provideRouter(routes, withComponentInputBinding()),
    // A classe acompanha a escolha do usuário ou a preferência do sistema.
    providePrimeNG({
      theme: { preset: Aura, options: { darkModeSelector: `.${CLASSE_ESCURO}` } },
      translation: TEXTOS_PRIMENG,
    }),
  ],
};
