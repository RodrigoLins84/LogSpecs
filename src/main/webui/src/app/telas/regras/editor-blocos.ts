import {
  afterNextRender,
  Component,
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
import { tema } from './blocos/tema';
import { Alteracao, ItemEditado } from './edicao';
import { ConjuntoRegras, TipoItem } from './modelo';

/**
 * Espaço de trabalho de um item. Lê o item só ao ser criado: depois, os blocos é que mandam. Para abrir outro item, a
 * tela cria outro editor.
 */
@Component({
  selector: 'app-editor-blocos',
  template: `<div #area class="area"></div>`,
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
  `,
})
export class EditorBlocos {
  readonly item = input.required<ItemEditado>();
  /** O conjunto a que o item pertence, com as mudanças. Alimenta as listas dos blocos. */
  readonly conjunto = input.required<ConjuntoRegras>();
  readonly somenteLeitura = input(false);
  readonly alterado = output<Alteracao>();

  private readonly area = viewChild.required<ElementRef<HTMLElement>>('area');
  private readonly workspace = signal<Blockly.WorkspaceSvg | undefined>(undefined);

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
      zoom: { controls: true, wheel: false, startScale: 0.9, minScale: 0.4, maxScale: 2 },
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
