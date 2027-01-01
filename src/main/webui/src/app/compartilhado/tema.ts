import { Component, computed, DOCUMENT, effect, inject, Injectable, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Select } from 'primeng/select';
import { fromEvent, map } from 'rxjs';

const GUARDADO = 'logspec.tema';
/** Classe do elemento raiz no tema escuro. O PrimeNG e o `styles.css` olham para ela. */
export const CLASSE_ESCURO = 'escuro';

const OPCOES = [
  { valor: 'sistema', nome: 'Sistema', icone: 'pi pi-desktop' },
  { valor: 'claro', nome: 'Claro', icone: 'pi pi-sun' },
  { valor: 'escuro', nome: 'Escuro', icone: 'pi pi-moon' },
] as const;
type Escolha = (typeof OPCOES)[number]['valor'];

/** Claro, escuro ou o do sistema. A escolha fica guardada neste navegador. */
@Injectable({ providedIn: 'root' })
export class Tema {
  private readonly raiz = inject(DOCUMENT).documentElement;
  private readonly preferencia = window.matchMedia('(prefers-color-scheme: dark)');
  private readonly sistemaEscuro = toSignal(
    fromEvent(this.preferencia, 'change').pipe(map(() => this.preferencia.matches)),
    { initialValue: this.preferencia.matches },
  );

  readonly escolha = signal<Escolha>(
    OPCOES.find((o) => o.valor === localStorage.getItem(GUARDADO))?.valor ?? 'sistema',
  );
  private readonly escuro = computed(() =>
    this.escolha() === 'sistema' ? this.sistemaEscuro() : this.escolha() === 'escuro',
  );

  constructor() {
    effect(() => this.raiz.classList.toggle(CLASSE_ESCURO, this.escuro()));
  }

  escolher(escolha: Escolha): void {
    this.escolha.set(escolha);
    localStorage.setItem(GUARDADO, escolha);
  }
}

@Component({
  selector: 'app-seletor-de-tema',
  imports: [FormsModule, Select],
  template: `
    <p-select
      [options]="opcoes"
      optionLabel="nome"
      optionValue="valor"
      size="small"
      ariaLabel="Tema"
      [ngModel]="tema.escolha()"
      (ngModelChange)="tema.escolher($event)"
    >
      <ng-template #selectedItem let-o>
        <span class="opcao"><i [class]="o.icone" aria-hidden="true"></i>{{ o.nome }}</span>
      </ng-template>
      <ng-template #item let-o>
        <span class="opcao"><i [class]="o.icone" aria-hidden="true"></i>{{ o.nome }}</span>
      </ng-template>
    </p-select>
  `,
  styles: `
    .opcao {
      display: inline-flex;
      align-items: center;
      gap: 0.5rem;
    }
  `,
})
export class SeletorDeTema {
  protected readonly tema = inject(Tema);
  protected readonly opcoes = [...OPCOES];
}
