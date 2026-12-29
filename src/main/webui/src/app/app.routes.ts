import { Routes } from '@angular/router';

import { confirmarSaida } from './telas/regras/saida';

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'analises' },
  {
    path: 'analises',
    title: 'Análises · logspec',
    loadComponent: () => import('./telas/analises/analises').then((m) => m.Analises),
  },
  {
    path: 'analises/nova',
    title: 'Nova análise · logspec',
    loadComponent: () => import('./telas/nova-analise/nova-analise').then((m) => m.NovaAnalise),
  },
  {
    path: 'analises/:id',
    title: 'Resultado · logspec',
    loadComponent: () => import('./telas/resultado/resultado').then((m) => m.Resultado),
  },
  {
    path: 'logs',
    title: 'Logs · logspec',
    loadComponent: () => import('./telas/logs/logs').then((m) => m.Logs),
  },
  {
    path: 'logs/:id',
    title: 'Log · logspec',
    loadComponent: () => import('./telas/log/log').then((m) => m.Log),
  },
  {
    path: 'regras',
    title: 'Regras · logspec',
    loadComponent: () => import('./telas/regras/regras').then((m) => m.Regras),
    canDeactivate: [confirmarSaida],
  },
  {
    path: 'tipos-de-log',
    title: 'Tipos de log · logspec',
    loadComponent: () => import('./telas/tipos-de-log/tipos-de-log').then((m) => m.TiposDeLog),
  },
  {
    path: 'cadastro-de-logs',
    title: 'Cadastro de logs · logspec',
    loadComponent: () =>
      import('./telas/cadastro-de-logs/cadastro-de-logs').then((m) => m.CadastroDeLogs),
  },
  {
    path: 'configuracoes',
    title: 'Configurações · logspec',
    loadComponent: () => import('./telas/configuracoes/configuracoes').then((m) => m.Configuracoes),
  },
  { path: '**', redirectTo: 'analises' },
];
