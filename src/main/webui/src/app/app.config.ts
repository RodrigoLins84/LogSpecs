import { provideHttpClient } from '@angular/common/http';
import { ApplicationConfig, provideBrowserGlobalErrorListeners } from '@angular/core';
import { provideRouter, withComponentInputBinding } from '@angular/router';
import Aura from '@primeuix/themes/aura';
import { providePrimeNG } from 'primeng/config';

import { routes } from './app.routes';
import { TEXTOS_PRIMENG } from './compartilhado/textos-primeng';

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideHttpClient(),
    provideRouter(routes, withComponentInputBinding()),
    // Claro ou escuro conforme a preferência do sistema.
    providePrimeNG({
      theme: { preset: Aura, options: { darkModeSelector: 'system' } },
      translation: TEXTOS_PRIMENG,
    }),
  ],
};
