import { Component } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { MenuItem } from 'primeng/api';
import { Menubar } from 'primeng/menubar';

import { SeletorDeTema } from './compartilhado/tema';

@Component({
  selector: 'app-root',
  imports: [Menubar, RouterOutlet, SeletorDeTema],
  template: `
    <header>
      <p-menubar [model]="itens" ariaLabel="Menu principal">
        <ng-template #start>
          <span class="marca">
            <!-- Folha com uma engrenagem. Os dentes são o traço interrompido do círculo de fora. -->
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" aria-hidden="true">
              <path
                d="M10 21H5.5A1.5 1.5 0 0 1 4 19.5v-16A1.5 1.5 0 0 1 5.5 2H13l5 5v2.5M13 2v5h5M7.5 11H12M7.5 14.5H9.5"
                stroke-width="1.6"
                stroke-linecap="round"
                stroke-linejoin="round"
              />
              <circle cx="16.5" cy="17" r="3.3" stroke-width="1.8" />
              <circle
                cx="16.5"
                cy="17"
                r="4.9"
                stroke-width="2"
                pathLength="16"
                stroke-dasharray="1 1"
              />
            </svg>
            <strong>LogSpecs</strong>
          </span>
        </ng-template>
        <ng-template #end><app-seletor-de-tema /></ng-template>
      </p-menubar>
    </header>
    <main><router-outlet /></main>
  `,
  styles: `
    .marca {
      display: inline-flex;
      align-items: center;
      gap: 0.5rem;
      margin-inline: 0.5rem 1rem;
      font-size: 1.15rem;
    }
    .marca svg {
      width: 1.75rem;
      height: 1.75rem;
      color: light-dark(var(--p-primary-700), var(--p-primary-400));
    }
    main {
      padding: 1rem 1.5rem;
    }
  `,
})
export class App {
  protected readonly itens: MenuItem[] = [
    { label: 'Log', icon: 'pi pi-database', routerLink: '/' },
    {
      label: 'Análises',
      icon: 'pi pi-list',
      routerLink: '/analises',
      routerLinkActiveOptions: { exact: true },
    },
    { label: 'Regras', icon: 'pi pi-objects-column', routerLink: '/regras' },
    {
      label: 'Configurações',
      icon: 'pi pi-cog',
      items: [
        {
          label: 'Sumário dos logs',
          icon: 'pi pi-table',
          routerLink: '/logs',
          routerLinkActiveOptions: { exact: true },
        },
        { label: 'Tipos de log', icon: 'pi pi-tags', routerLink: '/tipos-de-log' },
        { label: 'Cadastro de logs', icon: 'pi pi-server', routerLink: '/cadastro-de-logs' },
        { label: 'Nova análise', icon: 'pi pi-upload', routerLink: '/analises/nova' },
        { label: 'Configurações do LLM', icon: 'pi pi-sparkles', routerLink: '/configuracoes' },
      ],
    },
  ];
}
