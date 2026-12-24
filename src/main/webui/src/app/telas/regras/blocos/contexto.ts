import * as Blockly from 'blockly/core';

import { ConjuntoRegras } from '../modelo';

/** Conjunto a que o item aberto pertence. As listas dos blocos leem daqui. */
const conjuntos = new WeakMap<Blockly.Workspace, () => ConjuntoRegras>();

export function definirContexto(
  workspace: Blockly.Workspace,
  conjunto: () => ConjuntoRegras,
): void {
  conjuntos.set(workspace, conjunto);
}

export function conjuntoDe(bloco: Blockly.Block): ConjuntoRegras | undefined {
  return conjuntos.get(bloco.workspace)?.();
}
