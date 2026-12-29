import { Component } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { MenuItem } from 'primeng/api';
import { Menubar } from 'primeng/menubar';

@Component({
  selector: 'app-root',
  imports: [Menubar, RouterOutlet],
  template: `
    <header>
      <p-menubar [model]="itens" ariaLabel="Menu principal">
        <ng-template #start><strong class="marca">logspec</strong></ng-template>
      </p-menubar>
    </header>
    <main><router-outlet /></main>
  `,
  styles: `
    .marca {
      margin-inline: 0.5rem 1rem;
    }
    main {
      padding: 1rem 1.5rem;
    }
  `,
})
export class App {
  protected readonly itens: MenuItem[] = [
    {
      label: 'Análises',
      icon: 'pi pi-list',
      routerLink: '/analises',
      routerLinkActiveOptions: { exact: true },
    },
    { label: 'Nova análise', icon: 'pi pi-upload', routerLink: '/analises/nova' },
    { label: 'Logs', icon: 'pi pi-database', routerLink: '/logs' },
    { label: 'Regras', icon: 'pi pi-objects-column', routerLink: '/regras' },
    { label: 'Tipos de log', icon: 'pi pi-tags', routerLink: '/tipos-de-log' },
    { label: 'Cadastro de logs', icon: 'pi pi-server', routerLink: '/cadastro-de-logs' },
    { label: 'Configurações', icon: 'pi pi-cog', routerLink: '/configuracoes' },
  ];
}
