import {
  afterNextRender,
  Component,
  computed,
  DestroyRef,
  effect,
  ElementRef,
  inject,
  input,
  output,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import * as Blockly from 'blockly/core';

import { definirContexto } from './blocos/contexto';
import { atualizarReferencias, DISPONIVEIS, prepararBlocos } from './blocos/definicoes';
import { EstadoDosBlocos, jsonParaBlocos } from './blocos/para-blocos';
import { converter } from './blocos/para-json';
import { blocoDoCaminho, explicar, ProblemaDoItem } from './blocos/problemas';
import { tema } from './blocos/tema';
import { Alteracao, ItemEditado } from './edicao';
import { ConjuntoRegras, TipoItem } from './modelo';
import type { Medida } from './teste/assistente-heartbeat';

/**
 * Espaço de trabalho de um item. Lê o item só ao ser criado: depois, os blocos é que mandam. Para abrir outro item, a
 * tela cria outro editor.
 */
@Component({
  selector: 'app-editor-blocos',
  template: `
    <div #area class="area"></div>
    @if (marcas().length) {
      <ul class="problemas" aria-label="Problemas neste item">
        @for (m of marcas(); track $index) {
          <li>
            <button type="button" (click)="irAo(m.bloco)">
              <i [class]="m.aviso ? 'pi pi-exclamation-triangle' : 'pi pi-times-circle'"></i>
              {{ m.aviso ? 'Aviso' : 'Erro' }}: {{ m.mensagem }}
            </button>
          </li>
        }
      </ul>
    }
  `,
  styles: `
    :host {
      display: flex;
      flex-direction: column;
      height: 100%;
    }
    .area {
      flex: 1;
      min-height: 0;
    }
    /* O azul do Blockly some no bloco raiz, que é escuro. */
    .area ::ng-deep .blocklyIconShape {
      fill: #facc15;
      stroke: #422006;
    }
    .area ::ng-deep .blocklyIconSymbol {
      fill: #422006;
    }
    .problemas {
      max-height: 8rem;
      margin: 0;
      padding: 0.25rem 0.5rem;
      overflow: auto;
      border-top: 1px solid var(--p-content-border-color);
      list-style: none;
    }
    button {
      padding: 0.25rem;
      border: 0;
      background: none;
      color: inherit;
      font: inherit;
      text-align: start;
      cursor: pointer;
    }
    .pi-times-circle {
      color: light-dark(var(--p-red-600), var(--p-red-400));
    }
    .pi-exclamation-triangle {
      color: light-dark(var(--p-orange-600), var(--p-orange-400));
    }
  `,
})
export class EditorBlocos {
  readonly item = input.required<ItemEditado>();
  /** O conjunto a que o item pertence, com as mudanças. Alimenta as listas dos blocos. */
  readonly conjunto = input.required<ConjuntoRegras>();
  readonly somenteLeitura = input(false);
  /** Os que o servidor encontrou neste item. */
  readonly problemas = input<readonly ProblemaDoItem[]>([]);
  readonly alterado = output<Alteracao>();

  private readonly area = viewChild.required<ElementRef<HTMLElement>>('area');
  private readonly workspace = signal<Blockly.WorkspaceSvg | undefined>(undefined);

  /** Os problemas do servidor e os que só os blocos têm, cada um no seu bloco. */
  protected readonly marcas = computed(() => {
    const workspace = this.workspace();
    const doItem = this.item().problemas.map((p) => ({ ...p, aviso: false }));
    if (!workspace) {
      return doItem;
    }
    const { lugares } = converter(workspace);
    return [
      ...doItem,
      ...this.problemas().flatMap(({ caminho, mensagem, aviso }) => {
        const lugar = blocoDoCaminho(lugares, caminho);
        return lugar
          ? [{ bloco: lugar.bloco, mensagem: explicar(lugar.campo, mensagem), aviso }]
          : [];
      }),
    ];
  });

  constructor() {
    const destruicao = inject(DestroyRef);
    afterNextRender(() => {
      const workspace = this.abrir();
      const tamanho = new ResizeObserver(() => Blockly.svgResize(workspace));
      tamanho.observe(this.area().nativeElement);
      destruicao.onDestroy(() => {
        tamanho.disconnect();
        workspace.dispose();
      });
      this.workspace.set(workspace);
    });

    effect(() => {
      const workspace = this.workspace();
      this.conjunto();
      if (workspace) {
        untracked(() => atualizarReferencias(workspace));
      }
    });

    effect(() => {
      const marcas = this.marcas();
      for (const bloco of this.workspace()?.getAllBlocks(false) ?? []) {
        const textos = marcas.filter((m) => m.bloco === bloco.id).map((m) => m.mensagem);
        bloco.setWarningText(textos.length ? textos.join('\n') : null);
      }
    });
  }

  protected irAo(id: string): void {
    const workspace = this.workspace();
    const bloco = workspace?.getBlockById(id);
    if (workspace && bloco) {
      workspace.centerOnBlock(id);
      Blockly.getFocusManager().focusNode(bloco);
    }
  }

  /** Põe os valores no bloco do heartbeat, como se fossem digitados. Um só desfazer volta todos. */
  preencherHeartbeat({ regra, chave, intervaloSegundos, toleranciaSegundos }: Medida): void {
    const bloco = this.workspace()
      ?.getTopBlocks(false)
      .find((b) => b.type === 'ls_heartbeat');
    if (!bloco) {
      return;
    }
    Blockly.Events.setGroup(true);
    try {
      bloco.setFieldValue(regra, 'REGRA');
      bloco.setFieldValue(chave.join(','), 'CHAVE');
      bloco.setFieldValue(intervaloSegundos, 'INTERVALO');
      bloco.setFieldValue(toleranciaSegundos, 'TOLERANCIA');
    } finally {
      Blockly.Events.setGroup(false);
    }
  }

  private abrir(): Blockly.WorkspaceSvg {
    prepararBlocos();
    const { tipo, json, posicao, blocos } = this.item();
    const workspace = Blockly.inject(this.area().nativeElement, {
      toolbox: this.somenteLeitura() ? undefined : ferramentas(tipo),
      readOnly: this.somenteLeitura(),
      theme: tema(),
      renderer: 'thrasos',
      media: 'blockly/',
      sounds: false,
      // Um bloco desativado, recolhido ou comentado não teria como ir para o JSON.
      disable: false,
      collapse: false,
      comments: false,
      trashcan: false,
      zoom: { controls: true, wheel: false, startScale: 0.8, minScale: 0.4, maxScale: 2 },
      move: { scrollbars: true, drag: true, wheel: true },
    });
    definirContexto(workspace, () => this.conjunto());

    // Montar os blocos não é uma mudança do usuário.
    Blockly.Events.disable();
    try {
      Blockly.serialization.workspaces.load(
        { ...(blocos ?? jsonParaBlocos(tipo, json, posicao)) },
        workspace,
      );
    } finally {
      Blockly.Events.enable();
    }
    workspace.clearUndo();
    workspace.addChangeListener((evento) => this.ouvir(workspace, evento));
    return workspace;
  }

  private ouvir(workspace: Blockly.WorkspaceSvg, evento: Blockly.Events.Abstract): void {
    const soltou =
      evento.type === Blockly.Events.BLOCK_DRAG && !(evento as Blockly.Events.BlockDrag).isStart;
    // No meio do arraste, o bloco está solto só de passagem.
    if ((evento.isUiEvent && !soltou) || workspace.isDragging()) {
      return;
    }
    const { item, problemas } = converter(workspace);
    if (!item) {
      return;
    }
    atualizarReferencias(workspace);
    const blocos = Blockly.serialization.workspaces.save(workspace) as unknown as EstadoDosBlocos;
    const raiz = blocos.blocks.blocks.find((b) => b.deletable === false);
    this.alterado.emit({
      json: item,
      blocos,
      problemas,
      posicao: { x: raiz?.x ?? 0, y: raiz?.y ?? 0 },
    });
  }
}

function ferramentas(tipo: TipoItem): Blockly.utils.toolbox.ToolboxDefinition | undefined {
  const grupos = DISPONIVEIS[tipo];
  return grupos.length
    ? {
        kind: 'flyoutToolbox',
        contents: grupos.flatMap(({ titulo, blocos }) => [
          { kind: 'label', text: titulo },
          ...blocos.map((type) => ({ kind: 'block', type })),
        ]),
      }
    : undefined;
}
